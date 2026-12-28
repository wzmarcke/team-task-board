# 团队任务板 Team Task Board

一个可完整运行的 Java 服务端学习项目：用户注册登录后管理自己的任务，支持状态筛选与统计；MySQL 保存正式数据，Redis 提供登录态和统计缓存，WebSocket 实时推送任务变化，Nginx 统一对外代理，Docker Compose 编排完整环境。

> 项目从零基础 Java 开始逐步完成，所有教学内容与阶段代码见 [学习汇总](docs/learning-notes.html)，整体知识地图见 [Java 后端框架图解](docs/java-backend-framework-map.html)。当前 v1 是带用户数据隔离的个人任务板后端，“团队/多人协作”是后续产品方向。

## 功能

- 用户注册与登录：BCrypt 密码哈希、随机 Bearer Token、Redis 12 小时登录态、退出登录。
- 任务 CRUD：创建、查询列表、查询详情、修改状态、删除。
- 数据隔离：每条任务属于创建用户，查询和写操作同时校验 id 与 user_id。
- 状态筛选：TODO、DOING、DONE。
- 任务统计：按当前用户统计 total、todo、doing、done。
- Redis 缓存：统计结果缓存 60 秒；创建、改状态、删除后主动删除缓存。
- 实时通知：通过 WebSocket 接收 TASK_CREATED、TASK_STATUS_UPDATED、TASK_DELETED。
- 统一错误处理：参数错误 400、未登录 401、不存在或越权隐藏为 404、用户名重复 409。
- 容器部署：应用、MySQL、Redis、Nginx 四个容器组成完整链路。

## 技术栈

| 层次 | 技术 |
|---|---|
| 语言与框架 | Java 21、Spring Boot 4.2.1、Spring MVC |
| 数据访问 | Spring JDBC、JdbcTemplate、HikariCP |
| 数据库 | MySQL 8.4 |
| 缓存与登录态 | Redis 7.4、Spring Data Redis |
| 实时通信 | 原生 WebSocket |
| 安全 | BCrypt、随机 Token、HandlerInterceptor |
| 网关 | Nginx 反向代理、WebSocket Upgrade |
| 构建与部署 | Maven Wrapper、Docker、Docker Compose |

## 架构

~~~text
浏览器 / PowerShell / 测试页
              |
          HTTP / WS
              |
       Nginx :8088（宿主机）
        /              \
   /api/*            /ws/*
        \              /
      Spring Boot app:8080
        |                |
   JdbcTemplate    StringRedisTemplate
        |                |
     MySQL:3306      Redis:6379
   users / tasks   登录 Token / 统计缓存
~~~

一次受保护的任务请求：

~~~text
Authorization: Bearer <token>
→ AuthInterceptor 查询 Redis 得到 currentUserId
→ TaskController 校验参数
→ TaskRepository 用 user_id 限制数据范围并执行 SQL
→ 写操作成功后删除 task:stats:userId
→ 返回 JSON，并通过 WebSocket 通知当前用户
~~~

## 接口

### 公开接口

| 方法 | 路径 | 作用 |
|---|---|---|
| POST | /api/auth/register | 注册，密码 BCrypt 哈希后写入 users |
| POST | /api/auth/login | 校验密码，返回 Redis Token |
| GET | /api/hello | 最小连通性测试 |
| GET | /api/greet?name=小明 | 查询参数与 JSON 示例 |

### 需要登录的接口

请求头：Authorization: Bearer 登录返回的 token

| 方法 | 路径 | 作用 |
|---|---|---|
| GET | /api/auth/me | 当前登录用户 |
| POST | /api/auth/logout | 删除 Token，并断开该 Token 的 WebSocket |
| POST | /api/tasks | 创建任务，默认状态 TODO |
| GET | /api/tasks | 当前用户任务列表 |
| GET | /api/tasks?status=DOING | 按状态筛选 |
| GET | /api/tasks/{id} | 当前用户的任务详情 |
| PATCH | /api/tasks/{id}/status | 修改为 TODO、DOING 或 DONE |
| DELETE | /api/tasks/{id} | 删除当前用户的任务 |
| GET | /api/tasks/stats | 当前用户任务统计（Redis 缓存） |
| WS | /ws/tasks?token=登录Token | 实时任务事件；握手也支持 Authorization 请求头 |

任务请求示例：

~~~json
{"title":"完成项目 README","priority":"HIGH"}
~~~

状态请求示例：

~~~json
{"status":"DOING"}
~~~

WebSocket 事件示例：

~~~json
{
  "type": "TASK_CREATED",
  "task": {
    "id": 10,
    "userId": 1,
    "title": "完成项目 README",
    "priority": "HIGH",
    "status": "TODO"
  },
  "occurredAt": "2026-12-25T13:29:16Z"
}
~~~

## 快速启动

### 环境

- JDK 21
- Docker Desktop，支持 Docker Compose
- PowerShell 或 Git Bash

本项目 Dockerfile 直接使用本机 Maven 打好的 JAR，避免容器构建阶段重复下载大型 Maven 基础镜像。

### 1. 打包

在项目根目录执行：

~~~powershell
cd D:\workspace\就业\team-task-board
.\mvnw.cmd "-Dmaven.test.skip=true" package
~~~

成功后生成 target/team-task-board-0.0.1-SNAPSHOT.jar。

### 2. 构建并启动

~~~powershell
docker compose up -d --build
docker compose ps
docker compose logs --tail=80 app
~~~

四个服务应正常启动：

~~~text
taskboard-mysql    healthy
taskboard-redis    healthy
taskboard-app      Up
taskboard-nginx    Up，宿主机端口 8088
~~~

### 3. 验证

~~~powershell
Invoke-RestMethod "http://localhost:8088/api/hello"
~~~

预期返回 Hello, Spring Boot!。

打开 WebSocket 测试页：

~~~text
http://localhost:8088/ws-test.html
~~~

也可以直接访问 `http://localhost:8088/`，应用会 302 跳转到该测试页。

## 本地开发模式

只把 MySQL 和 Redis 放进 Docker，Spring Boot 在 IDE 或终端运行：

~~~powershell
docker compose up -d mysql redis
.\mvnw.cmd spring-boot:run
~~~

此时应用读取 src/main/resources/application.properties：

~~~properties
spring.datasource.url=jdbc:mysql://localhost:3306/taskboard?...
spring.data.redis.host=localhost
spring.data.redis.port=6379
~~~

容器模式下由 Compose 环境变量覆盖为 mysql:3306 和 redis:6379，两者不要混淆：在容器里，localhost 指容器自身。

## 配置

| 配置 | 本地默认值 | 说明 |
|---|---|---|
| server.port | 8080 | Spring Boot 内部端口 |
| spring.datasource.url | jdbc:mysql://localhost:3306/taskboard... | 容器中覆盖为 mysql 服务名 |
| spring.datasource.username | taskboard | 数据库用户 |
| spring.datasource.password | taskboard123 | 仅本地学习使用 |
| spring.sql.init.mode | always | 启动时执行 schema.sql |
| spring.data.redis.host | localhost | 容器中覆盖为 redis |
| Token TTL | 43200 秒 | 12 小时固定有效期 |
| 统计缓存 TTL | 60 秒 | 写操作同时主动删除缓存 |

## 数据库

src/main/resources/schema.sql 自动创建：

- users：id、username、password_hash、created_at，用户名唯一。
- tasks：id、user_id、title、priority、status、创建时间、更新时间；user_id 外键关联 users。

旧版数据库增加任务归属使用一次性脚本 [002_add_task_owner.sql](db/manual/002_add_task_owner.sql)。全新数据库直接使用最新 schema.sql。

数据卷：

- taskboard_mysql_data：MySQL 数据。
- taskboard_redis_data：Redis AOF 数据。

docker compose down 保留数据；docker compose down -v 会删除卷和数据库，仅在想完全重置本地环境时使用。

## 项目结构

~~~text
team-task-board/
├─ src/main/java/com/example/taskboard/
│  ├─ config/         WebMvc 拦截器配置、WebSocket 注册
│  ├─ controller/     Auth、Task、Hello 与统一异常处理
│  ├─ dto/            注册、登录、创建任务、修改状态请求/响应
│  ├─ interceptor/    HTTP Token 拦截器
│  ├─ model/          Task、TaskStats、TaskEvent、User 等模型
│  ├─ repository/     JdbcTemplate 数据访问
│  ├─ service/        Token、统计缓存、实时通知
│  └─ websocket/      WebSocket 处理器与握手鉴权
├─ src/main/resources/
│  ├─ application.properties
│  ├─ schema.sql
│  └─ static/ws-test.html
├─ nginx/default.conf
├─ Dockerfile
├─ compose.yaml
├─ docs/              学习汇总与框架图解
└─ db/manual/         旧库升级脚本
~~~

## 已验证的完整链路

- Maven 编译与可执行 JAR 打包成功。
- 应用容器镜像构建成功，四个容器同时运行。
- 经 Nginx 登录、读写 MySQL、查询 Redis 统计成功。
- 经 Nginx 建立 WebSocket 后，创建任务实际收到 TASK_CREATED 推送。
- Redis TTL 与任务写入后的缓存删除已验证。

## 自动化测试

运行全部 JUnit 测试：

~~~powershell
.\mvnw.cmd test
~~~

当前共 38 个测试通过：37 个隔离的 JUnit/Mockito 单元测试覆盖首页跳转、注册登录、任务校验与写后副作用、Token 规则、统计缓存、HTTP 鉴权、WebSocket 握手、按用户推送、退出断连和失败清理；另 1 个 `@SpringBootTest` 验证 Spring 上下文。上下文测试会连接本机 MySQL，因此先保持 Compose 中的 `mysql` 服务运行。

在 `docker compose up -d` 后，可经 Nginx 执行真实链路冒烟脚本：

~~~powershell
pwsh -NoProfile -File .\scripts\smoke-test.ps1
~~~

脚本使用随机用户名创建两名测试用户，实际经过 `http://localhost:8088` 验证注册登录、400/401/404/409、任务归属隔离、统计写入后失效、三类 WebSocket 事件与退出后 Token 失效。脚本会清理测试任务，测试用户仍保留在本地数据库。

## 当前限制

- 这是实习作品与学习项目，接口使用 HTTP 明文，正式部署必须使用 HTTPS/WSS。
- WebSocket 浏览器示例通过查询参数传 Token，可能进入代理访问日志；生产可改为短期票据或安全 Cookie。
- Token 固定 12 小时过期，尚未实现滑动续期、刷新 Token、验证码、登录限流和多设备管理；登出会关闭当前 Token 的 WebSocket，自然过期的长连接要等断开后重新握手才会重新鉴权。
- 本地数据库与 Redis 密码写在开发配置中，生产必须使用环境变量或密钥管理。
- 尚未实现前端任务管理页面、项目/团队多成员权限、找回密码和审计日志。
- 未实现完整 Spring Security 过滤链，目前采用轻量 Redis Token + HandlerInterceptor，适合展示对认证流程的理解。
- 自动化测试以单元测试和单机冒烟脚本为主，尚未加入 Testcontainers 隔离数据库测试与持续集成流水线；真实 SQL 归属隔离由冒烟脚本验证。
- 数据库写入与 Redis 缓存删除不在同一事务内，缓存删除失败会返回 500 且数据库已提交；当前用 60 秒 TTL 限制陈旧时间，生产化方案见 [项目复盘](docs/project-review.md)。

## 简历描述参考

> 在 AI 辅助学习与代码评审下完成个人任务板后端：基于 Java 21 / Spring Boot / JdbcTemplate 实现 REST 任务 CRUD，使用 BCrypt、Redis Token 与 HandlerInterceptor 完成认证，通过 `id + user_id` 查询约束实现用户数据隔离；以 Redis Hash 实现 60 秒统计缓存并在写操作后主动失效，基于原生 WebSocket 推送用户级任务事件，使用 Nginx 统一代理并以 Docker Compose 编排四容器环境。补充 37 个 JUnit/Mockito 单元测试与可重复的端到端冒烟脚本，定位并修复超长任务标题绕过接口校验、落库触发 500 的边界缺陷。
