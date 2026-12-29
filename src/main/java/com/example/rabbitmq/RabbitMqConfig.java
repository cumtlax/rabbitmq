package com.example.rabbitmq;

import org.springframework.amqp.core.AnonymousQueue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMqConfig {

    // 每次运行生成一条独立的临时队列，两个消费者共享它。连接关闭后队列自动删除。
    @Bean
    public AnonymousQueue feedQueue() {
        return new AnonymousQueue(() -> "demo.v18.feed." + java.util.UUID.randomUUID());
    }
}
