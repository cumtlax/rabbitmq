package com.example.rabbitmq;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

@SpringBootApplication
public class RabbitMqDemoApplication {

    public static void main(String[] args) {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        // ApplicationRunner 等到所有批次处理完才返回，随后关闭监听器和连接。
        SpringApplication.run(RabbitMqDemoApplication.class, args).close();
    }
}
