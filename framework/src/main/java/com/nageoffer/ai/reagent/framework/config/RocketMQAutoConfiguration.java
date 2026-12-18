package com.nageoffer.ai.reagent.framework.config;

import com.nageoffer.ai.reagent.framework.mq.producer.DelegatingTransactionListener;
import com.nageoffer.ai.reagent.framework.mq.producer.MessageQueueProducer;
import com.nageoffer.ai.reagent.framework.mq.producer.RocketMQProducerAdapter;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RocketMQAutoConfiguration {
    @Bean
    public DelegatingTransactionListener delegatingTransactionListener() {
        return new DelegatingTransactionListener();
    }

    @Bean
    public MessageQueueProducer messageQueueProducer(RocketMQTemplate rocketMQTemplate,
                                                     DelegatingTransactionListener transactionListener) {
        return new RocketMQProducerAdapter(rocketMQTemplate, transactionListener);
    }
}
