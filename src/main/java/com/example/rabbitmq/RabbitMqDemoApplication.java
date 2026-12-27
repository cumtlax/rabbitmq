package com.example.rabbitmq;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

@SpringBootApplication
public class RabbitMqDemoApplication {

    public static void main(String[] args) {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        var context = SpringApplication.run(RabbitMqDemoApplication.class, args);
        // run() 已等到发布结果。只发送时关闭 Java 连接，队列和消息仍由 RabbitMQ 保存。
        if (context.getBean(ApplicationArguments.class).containsOption("store")) {
            context.close();
        }
    }
}
