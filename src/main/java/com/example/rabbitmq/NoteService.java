package com.example.rabbitmq;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NoteService {
    @Autowired private NoteMapper notes;
    @Autowired private OutboxTaskMapper tasks;
    @Autowired private NotificationMapper notifications;

    // 同一数据库事务内写两张表。提交后，后台投递器才能看到任务。
    @Transactional
    public void publish(String id, String title, boolean simulateRollback) {
        notes.insert(new Note(id, title));
        if (simulateRollback) {
            throw new IllegalStateException("模拟任务写入前失败，笔记和任务一起回滚");
        }
        tasks.insert(new OutboxTask(id, "PENDING"));
    }

    // 只模拟一位粉丝。通知本身的主键就是幂等键，避免先查再写的并发竞争。
    @Transactional
    public void notifyFollower(String id) {
        Note note = notes.selectById(id);
        if (note == null) {
            throw new IllegalArgumentException("找不到笔记 " + id);
        }
        notifications.insert(new Notification(id, "你关注的博主发布了《" + note.title + "》"));
    }
}
