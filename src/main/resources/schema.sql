-- 一篇笔记只触发一次发布事件，只通知一位示例粉丝，三张表共用这个业务 ID。
CREATE TABLE IF NOT EXISTS note (
    id VARCHAR(36) PRIMARY KEY,
    title VARCHAR(200) NOT NULL
);
CREATE TABLE IF NOT EXISTS outbox_task (
    id VARCHAR(36) PRIMARY KEY REFERENCES note(id),
    status VARCHAR(10) NOT NULL CHECK (status IN ('PENDING','SENT'))
);
-- 主键阻止同一次发布生成两条通知，进程重启后仍然有效。
CREATE TABLE IF NOT EXISTS notification (
    id VARCHAR(36) PRIMARY KEY,
    content VARCHAR(300) NOT NULL
);
