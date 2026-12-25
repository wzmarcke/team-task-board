-- 仅在已经创建过旧版 tasks 表的本地数据库执行一次。
-- 新数据库直接由 schema.sql 创建最新结构，不需要执行本文件。
ALTER TABLE tasks ADD COLUMN user_id BIGINT NULL AFTER id;

UPDATE tasks
SET user_id = (SELECT MIN(id) FROM users)
WHERE user_id IS NULL;

ALTER TABLE tasks MODIFY COLUMN user_id BIGINT NOT NULL;

ALTER TABLE tasks
ADD CONSTRAINT fk_tasks_user FOREIGN KEY (user_id) REFERENCES users(id);
