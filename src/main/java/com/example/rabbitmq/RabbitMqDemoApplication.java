package com.example.rabbitmq;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

@SpringBootApplication
public class RabbitMqDemoApplication {

    public static void main(String[] args) {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        // 启动后持续监听队列，方便在管理界面再发消息做实验。
        SpringApplication.run(RabbitMqDemoApplication.class, args);
    }
}
