param(
    [string]$BaseUrl = "http://localhost:8088"
)

$ErrorActionPreference = "Stop"
$BaseUrl = $BaseUrl.TrimEnd("/")
$runSuffix = [guid]::NewGuid().ToString("N").Substring(0, 8)
$aliceUsername = "smoke_a_$runSuffix"
$bobUsername = "smoke_b_$runSuffix"
$password = "SmokePass123!"

function Invoke-Api {
    param(
        [Parameter(Mandatory)][string]$Method,
        [Parameter(Mandatory)][string]$Path,
        [object]$Body,
        [hashtable]$Headers,
        [int]$ExpectedStatus = 200
    )

    $request = @{
        Method = $Method
        Uri = "$BaseUrl$Path"
        SkipHttpErrorCheck = $true
        TimeoutSec = 10
        ErrorAction = "Stop"
    }
    if ($null -ne $Body) {
        $request.ContentType = "application/json; charset=utf-8"
        $request.Body = $Body | ConvertTo-Json -Compress -Depth 10
    }
    if ($null -ne $Headers) {
        $request.Headers = $Headers
    }

    $response = Invoke-WebRequest @request
    if ([int]$response.StatusCode -ne $ExpectedStatus) {
        throw "$Method $Path expected HTTP $ExpectedStatus but got $([int]$response.StatusCode): $($response.Content)"
    }

    $parsedBody = $null
    if (-not [string]::IsNullOrWhiteSpace($response.Content)) {
        try {
            $parsedBody = $response.Content | ConvertFrom-Json
        }
        catch {
            $parsedBody = $response.Content
        }
    }
    return [pscustomobject]@{
        StatusCode = [int]$response.StatusCode
        Body = $parsedBody
    }
}

function Assert-True {
    param([bool]$Condition, [string]$Message)
    if (-not $Condition) {
        throw "Assertion failed: $Message"
    }
}

function Assert-Equal {
    param([object]$Actual, [object]$Expected, [string]$Message)
    if ($Actual -ne $Expected) {
        throw "Assertion failed: $Message (expected=$Expected, actual=$Actual)"
    }
}

function Assert-Stats {
    param([object]$Stats, [long]$Total, [long]$Todo, [long]$Doing, [long]$Done, [string]$Step)
    Assert-Equal ([long]$Stats.total) $Total "$Step total"
    Assert-Equal ([long]$Stats.todo) $Todo "$Step todo"
    Assert-Equal ([long]$Stats.doing) $Doing "$Step doing"
    Assert-Equal ([long]$Stats.done) $Done "$Step done"
}

function Receive-WebSocketEvent {
    param(
        [Parameter(Mandatory)][System.Net.WebSockets.ClientWebSocket]$Socket,
        [int]$TimeoutSeconds = 8
    )

    $buffer = [byte[]]::new(16384)
    $segment = [System.ArraySegment[byte]]::new($buffer)
    $timeout = [System.Threading.CancellationTokenSource]::new($TimeoutSeconds * 1000)
    try {
        $result = $Socket.ReceiveAsync($segment, $timeout.Token).GetAwaiter().GetResult()
    }
    catch {
        throw "Timed out or failed while waiting for WebSocket event: $($_.Exception.Message)"
    }
    finally {
        $timeout.Dispose()
    }

    if ($result.MessageType -ne [System.Net.WebSockets.WebSocketMessageType]::Text) {
        throw "Expected a text WebSocket event but received $($result.MessageType)"
    }
    $text = [System.Text.Encoding]::UTF8.GetString($buffer, 0, $result.Count)
    return $text | ConvertFrom-Json
}

function Assert-TaskEvent {
    param([object]$Event, [string]$Type, [long]$TaskId, [string]$Status, [string]$Step)
    Assert-Equal $Event.type $Type "$Step event type"
    Assert-Equal ([long]$Event.task.id) $TaskId "$Step task id"
    Assert-Equal $Event.task.status $Status "$Step task status"
    Assert-True (-not [string]::IsNullOrWhiteSpace([string]$Event.occurredAt)) "$Step occurredAt"
}

Write-Host "Smoke test target: $BaseUrl"

$hello = Invoke-Api -Method GET -Path "/api/hello"
Assert-True ($hello.Body -match "Hello") "/api/hello response"
Write-Host "[PASS] Nginx reaches the Spring Boot app"

$registeredAlice = Invoke-Api -Method POST -Path "/api/auth/register" -ExpectedStatus 201 -Body @{
    username = $aliceUsername
    password = $password
}
$registeredBob = Invoke-Api -Method POST -Path "/api/auth/register" -ExpectedStatus 201 -Body @{
    username = $bobUsername
    password = $password
}
$duplicate = Invoke-Api -Method POST -Path "/api/auth/register" -ExpectedStatus 409 -Body @{
    username = $aliceUsername
    password = $password
}
Assert-Equal $registeredAlice.Body.username $aliceUsername "normalized registered username"
Assert-True ([long]$registeredAlice.Body.id -gt 0) "registered user id"
Assert-True ((Invoke-Api -Method POST -Path "/api/auth/login" -ExpectedStatus 401 -Body @{
    username = $aliceUsername
    password = "WrongPass123!"
}).StatusCode -eq 401) "wrong password returns 401"
Write-Host "[PASS] Register, duplicate-name handling and login validation"

$aliceLogin = (Invoke-Api -Method POST -Path "/api/auth/login" -Body @{
    username = $aliceUsername
    password = $password
}).Body
$bobLogin = (Invoke-Api -Method POST -Path "/api/auth/login" -Body @{
    username = $bobUsername
    password = $password
}).Body
$aliceHeaders = @{ Authorization = "Bearer $($aliceLogin.token)" }
$bobHeaders = @{ Authorization = "Bearer $($bobLogin.token)" }
Assert-Equal $aliceLogin.tokenType "Bearer" "token type"
Assert-Equal ([long]$aliceLogin.expiresInSeconds) 43200 "token expiresInSeconds"
$me = (Invoke-Api -Method GET -Path "/api/auth/me" -Headers $aliceHeaders).Body
Assert-Equal ([long]$me.id) ([long]$aliceLogin.user.id) "current user id"
(Invoke-Api -Method GET -Path "/api/tasks" -ExpectedStatus 401).StatusCode | Out-Null
Write-Host "[PASS] Login issues Bearer Token; protected endpoints reject anonymous calls"

$longTitle = "题" * 201
$tooLong = Invoke-Api -Method POST -Path "/api/tasks" -Headers $aliceHeaders -ExpectedStatus 400 -Body @{
    title = $longTitle
    priority = "NORMAL"
}
Assert-Equal $tooLong.Body.error "任务标题不能超过 200 个字符" "overlong title error"
$badPriority = Invoke-Api -Method POST -Path "/api/tasks" -Headers $aliceHeaders -ExpectedStatus 400 -Body @{
    title = "invalid priority"
    priority = "URGENT"
}
Assert-True (-not [string]::IsNullOrWhiteSpace([string]$badPriority.Body.error)) "invalid priority error"
Write-Host "[PASS] Invalid task input returns 400 before reaching MySQL"

$socket = [System.Net.WebSockets.ClientWebSocket]::new()
try {
    $wsConnectTimeout = [System.Threading.CancellationTokenSource]::new(5000)
    try {
        $wsUri = [Uri]("ws://localhost:8088/ws/tasks?token=$([Uri]::EscapeDataString([string]$aliceLogin.token))")
        if (-not $BaseUrl.StartsWith("http://")) {
            throw "The built-in WebSocket check currently expects a local http:// target"
        }
        $socket.ConnectAsync($wsUri, $wsConnectTimeout.Token).GetAwaiter().GetResult() | Out-Null
    }
    finally {
        $wsConnectTimeout.Dispose()
    }
    Assert-Equal $socket.State ([System.Net.WebSockets.WebSocketState]::Open) "WebSocket state"
    Write-Host "[PASS] WebSocket handshake through Nginx accepted a Redis-backed token"

    $taskOne = (Invoke-Api -Method POST -Path "/api/tasks" -Headers $aliceHeaders -Body @{
        title = "smoke task one $runSuffix"
        priority = "HIGH"
    }).Body
    Assert-TaskEvent (Receive-WebSocketEvent $socket) "TASK_CREATED" ([long]$taskOne.id) "TODO" "create task one"
    $stats = (Invoke-Api -Method GET -Path "/api/tasks/stats" -Headers $aliceHeaders).Body
    Assert-Stats $stats 1 1 0 0 "stats after first task"

    $taskTwo = (Invoke-Api -Method POST -Path "/api/tasks" -Headers $aliceHeaders -Body @{
        title = "smoke task two $runSuffix"
        priority = "NORMAL"
    }).Body
    Assert-TaskEvent (Receive-WebSocketEvent $socket) "TASK_CREATED" ([long]$taskTwo.id) "TODO" "create task two"
    $stats = (Invoke-Api -Method GET -Path "/api/tasks/stats" -Headers $aliceHeaders).Body
    Assert-Stats $stats 2 2 0 0 "stats after write invalidated cached count"

    $updated = (Invoke-Api -Method PATCH -Path "/api/tasks/$($taskOne.id)/status" -Headers $aliceHeaders -Body @{
        status = "doing"
    }).Body
    Assert-Equal $updated.status "DOING" "normalized status response"
    Assert-TaskEvent (Receive-WebSocketEvent $socket) "TASK_STATUS_UPDATED" ([long]$taskOne.id) "DOING" "update task one"
    $stats = (Invoke-Api -Method GET -Path "/api/tasks/stats" -Headers $aliceHeaders).Body
    Assert-Stats $stats 2 1 1 0 "stats after status change"

    $doing = @((Invoke-Api -Method GET -Path "/api/tasks?status=doing" -Headers $aliceHeaders).Body)
    Assert-Equal $doing.Count 1 "filtered task count"
    Assert-Equal ([long]$doing[0].id) ([long]$taskOne.id) "filtered task id"
    Write-Host "[PASS] MySQL writes, Redis stats invalidation and TASK_CREATED/TASK_STATUS_UPDATED events"

    (Invoke-Api -Method GET -Path "/api/tasks/$($taskOne.id)" -Headers $bobHeaders -ExpectedStatus 404).StatusCode | Out-Null
    (Invoke-Api -Method PATCH -Path "/api/tasks/$($taskOne.id)/status" -Headers $bobHeaders -ExpectedStatus 404 -Body @{
        status = "DONE"
    }).StatusCode | Out-Null
    (Invoke-Api -Method DELETE -Path "/api/tasks/$($taskOne.id)" -Headers $bobHeaders -ExpectedStatus 404).StatusCode | Out-Null
    $bobStats = (Invoke-Api -Method GET -Path "/api/tasks/stats" -Headers $bobHeaders).Body
    Assert-Stats $bobStats 0 0 0 0 "other user stats"
    $aliceTask = (Invoke-Api -Method GET -Path "/api/tasks/$($taskOne.id)" -Headers $aliceHeaders).Body
    Assert-Equal $aliceTask.status "DOING" "task survives Bob's rejected writes"
    Write-Host "[PASS] User B cannot read, update or delete User A's task (404); caches remain isolated"

    (Invoke-Api -Method DELETE -Path "/api/tasks/$($taskTwo.id)" -Headers $aliceHeaders -ExpectedStatus 204).StatusCode | Out-Null
    Assert-TaskEvent (Receive-WebSocketEvent $socket) "TASK_DELETED" ([long]$taskTwo.id) "TODO" "delete task two"
    $stats = (Invoke-Api -Method GET -Path "/api/tasks/stats" -Headers $aliceHeaders).Body
    Assert-Stats $stats 1 0 1 0 "stats after deleting TODO task"

    (Invoke-Api -Method DELETE -Path "/api/tasks/$($taskOne.id)" -Headers $aliceHeaders -ExpectedStatus 204).StatusCode | Out-Null
    Assert-TaskEvent (Receive-WebSocketEvent $socket) "TASK_DELETED" ([long]$taskOne.id) "DOING" "delete task one"
    $stats = (Invoke-Api -Method GET -Path "/api/tasks/stats" -Headers $aliceHeaders).Body
    Assert-Stats $stats 0 0 0 0 "stats after deleting final task"
    Write-Host "[PASS] Delete invalidates stats and publishes TASK_DELETED"

    $closeTimeout = [System.Threading.CancellationTokenSource]::new(5000)
    try {
        $socket.CloseAsync(
            [System.Net.WebSockets.WebSocketCloseStatus]::NormalClosure,
            "smoke complete",
            $closeTimeout.Token).GetAwaiter().GetResult() | Out-Null
    }
    finally {
        $closeTimeout.Dispose()
    }
}
finally {
    if ($socket.State -eq [System.Net.WebSockets.WebSocketState]::Open) {
        $socket.Abort()
    }
    $socket.Dispose()
}

(Invoke-Api -Method POST -Path "/api/auth/logout" -Headers $aliceHeaders -ExpectedStatus 204).StatusCode | Out-Null
try {
    Invoke-Api -Method GET -Path "/api/tasks" -Headers $aliceHeaders -ExpectedStatus 401 | Out-Null
}
catch {
    throw "Revoked token was still accepted: $($_.Exception.Message)"
}
(Invoke-Api -Method POST -Path "/api/auth/logout" -Headers $bobHeaders -ExpectedStatus 204).StatusCode | Out-Null
Write-Host "[PASS] Logout revokes the Redis token immediately"
Write-Host "All smoke checks passed."
