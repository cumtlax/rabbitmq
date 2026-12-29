package com.example.rabbitmq;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

@SpringBootApplication
public class RabbitMqDemoApplication {

    public static void main(String[] args) {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        // 打印完四组路由结果后关闭连接，临时队列随之删除。
        SpringApplication.run(RabbitMqDemoApplication.class, args).close();
    }
}
