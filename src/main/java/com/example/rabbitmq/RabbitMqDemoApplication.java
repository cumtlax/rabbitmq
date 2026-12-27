package com.example.rabbitmq;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

@SpringBootApplication
public class RabbitMqDemoApplication {

    public static void main(String[] args) {
        // 统一用 UTF-8 输出中文，避免在部分终端出现乱码。
        System.setOut(new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8));
        ConfigurableApplicationContext context = SpringApplication.run(RabbitMqDemoApplication.class, args);
        // 示例完成后主动退出，否则监听器线程会继续等待新消息。
        System.exit(SpringApplication.exit(context));
    }
}
