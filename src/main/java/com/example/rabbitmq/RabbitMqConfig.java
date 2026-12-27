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

/** 只声明本示例需要的 RabbitMQ 拓扑：一个交换机、一条队列、一条绑定。 */
@Configuration
public class RabbitMqConfig {

    public static final String EXCHANGE = "demo.v15.exchange";
    public static final String QUEUE = "demo.v15.queue";
    public static final String ROUTING_KEY = "demo.v15.message";
    public static final String DEAD_EXCHANGE = "demo.v15.dead.exchange";
    public static final String DEAD_QUEUE = "demo.v15.dead.queue";
    public static final String DEAD_ROUTING_KEY = "demo.v15.dead";

    @Bean
    public RabbitAdmin rabbitAdmin(ConnectionFactory connectionFactory) {
        return new RabbitAdmin(connectionFactory);
    }

    /** 持久化直连交换机，重启后保留路由规则。交换机本身不保存待消费的消息。 */
    @Bean
    public DirectExchange exchange() {
        return new DirectExchange(EXCHANGE, true, false);
    }

    /** 进入死信的消息会先到这个交换机，再按 dead routing key 进入死信队列。 */
    @Bean
    public DirectExchange deadExchange() {
        return new DirectExchange(DEAD_EXCHANGE, true, false);
    }

    /** durable 保留队列定义。队列里的每条消息能否恢复，还要看发送时的 deliveryMode。 */
    @Bean
    public Queue queue() {
        return QueueBuilder.durable(QUEUE)
                .withArgument("x-dead-letter-exchange", DEAD_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", DEAD_ROUTING_KEY)
                .build();
    }

    /** routing key 相同，消息才能从交换机进入这条队列。 */
    @Bean
    public Binding binding(Queue queue, DirectExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(ROUTING_KEY);
    }

    @Bean
    public Queue deadQueue() {
        return QueueBuilder.durable(DEAD_QUEUE).build();
    }

    @Bean
    public Binding deadBinding(Queue deadQueue, DirectExchange deadExchange) {
        return BindingBuilder.bind(deadQueue).to(deadExchange).with(DEAD_ROUTING_KEY);
    }
}
