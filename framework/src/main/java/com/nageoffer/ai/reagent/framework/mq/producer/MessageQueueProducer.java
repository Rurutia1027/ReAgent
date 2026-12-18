package com.nageoffer.ai.reagent.framework.mq.producer;

import org.apache.rocketmq.client.producer.SendResult;

import java.util.function.Consumer;

public interface MessageQueueProducer {
    /**
     * send normal message
     *
     * @param topic   message destination topic name
     * @param keys    message inner biz key can be used for idempotency checking
     * @param bizDesc biz description, used for logging flag
     * @param body    biz info payload
     * @return RocketMQ response result {@link SendResult} which includes msgId, sendStatus
     */
    SendResult send(String topic, String keys, String bizDesc, Object body);

    /**
     * send transactional message
     * <p>
     * Flow: send half message -> run the local transaction -> commit or rollback based on
     * the outcome.
     * <p>
     * Broker transaction checks are handled by a topic-registered
     * {@link TransactionChecker}. Register it ahead of time via
     * {@link DelegatingTransactionListener#registerChecker(String, TransactionChecker)}
     *
     * @param topic            destination topic
     * @param keys             biz keys
     * @param bizDesc          biz description (for logging)
     * @param body             biz payload
     * @param localTransaction local transaction to run after the half message is sent;
     *                         throwing an exception rolls the message back
     */
    void sendInTransaction(String topic, String keys, String bizDesc, Object body,
                           Consumer<Object> localTransaction);
}
