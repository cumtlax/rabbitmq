package com.example.rabbitmq;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 等待队列负责计时，评估队列负责把到期的任务交给消费者。 */
@Configuration
public class RabbitMqConfig {

    public static final int DELAY_MS = 5000;
    public static final String EXCHANGE = "demo.v17.delay.exchange";
    public static final String QUEUE = "demo.v17.delay.queue";
    public static final String ROUTING_KEY = "note.published";
    public static final String EVAL_EXCHANGE = "demo.v17.evaluate.exchange";
    public static final String EVAL_QUEUE = "demo.v17.evaluate.queue";
    public static final String EVAL_ROUTING_KEY = "note.evaluate";

    @Bean
    public RabbitAdmin rabbitAdmin(ConnectionFactory connectionFactory) {
        return new RabbitAdmin(connectionFactory);
    }

    /** 持久化直连交换机，重启后保留路由规则。交换机本身不保存待消费的消息。 */
    @Bean
    public DirectExchange exchange() {
        return new DirectExchange(EXCHANGE, true, false);
    }

    /** 等待队列把过期消息转发到这个交换机。 */
    @Bean
    public DirectExchange evalExchange() {
        return new DirectExchange(EVAL_EXCHANGE, true, false);
    }

    /** 这里没有消费者。每条消息从入队开始计时，5 秒后过期并走死信路由。 */
    @Bean
    public Queue queue() {
        return QueueBuilder.durable(QUEUE)
                .withArgument("x-message-ttl", DELAY_MS)
                .withArgument("x-dead-letter-exchange", EVAL_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", EVAL_ROUTING_KEY)
                .build();
    }

    /** routing key 相同，消息才能从交换机进入这条队列。 */
    @Bean
    public Binding binding(Queue queue, DirectExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(ROUTING_KEY);
    }

    @Bean
    public Queue evalQueue() {
        return QueueBuilder.durable(EVAL_QUEUE).build();
    }

    @Bean
    public Binding evalBinding(Queue evalQueue, DirectExchange evalExchange) {
        return BindingBuilder.bind(evalQueue).to(evalExchange).with(EVAL_ROUTING_KEY);
    }
}
