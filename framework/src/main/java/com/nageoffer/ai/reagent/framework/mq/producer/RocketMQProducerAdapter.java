package com.nageoffer.ai.reagent.framework.mq.producer;

import cn.hutool.core.util.StrUtil;
import com.nageoffer.ai.reagent.framework.mq.MessageWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.client.producer.TransactionSendResult;
import org.apache.rocketmq.common.message.MessageConst;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;

import java.util.UUID;
import java.util.function.Consumer;

@Slf4j
@RequiredArgsConstructor
public class RocketMQProducerAdapter implements MessageQueueProducer {

    private final RocketMQTemplate rocketMQTemplate;
    private final DelegatingTransactionListener transactionListener;

    // RocketMQ normal message deliver logic
    @Override
    public SendResult send(String topic, String keys, String bizDesc, Object body) {
        keys = StrUtil.isEmpty(keys) ? UUID.randomUUID().toString() : keys;

        // construction of message instance here
        // message structure: message header + message payload =
        // serialized (keys:string + payload:object)
        Message<MessageWrapper<Object>> message = MessageBuilder
                .withPayload(MessageWrapper.builder().keys(keys).body(body).build())
                .setHeader(MessageConst.PROPERTY_KEYS, keys)
                .build();

        SendResult sendResult;

        try {
            sendResult = rocketMQTemplate.syncSend(topic, message);
        } catch (Throwable ex) {
            log.error("[Producer] {} - failed to deliver message, topic: {}, keys: {}",
                    bizDesc, topic, keys, ex);
            throw ex;
        }

        log.info("[Producer] {} - delivery message result: {}, message ID: {}, keys: {}",
                bizDesc, sendResult.getSendStatus(), sendResult.getMsgId(), keys);
        return sendResult;
    }

    // RocketMQ transactional message deliver logic
    @Override
    public void sendInTransaction(String topic, String keys, String bizDesc, Object body, Consumer<Object> localTransaction) {
        keys = StrUtil.isEmpty(keys) ? UUID.randomUUID().toString() : keys;
        String txId = UUID.randomUUID().toString();

        transactionListener.registerLocalTransaction(txId, localTransaction);

        Message<MessageWrapper<Object>> message = MessageBuilder
                .withPayload(MessageWrapper.builder().keys(keys).body(body).build())
                .setHeader(MessageConst.PROPERTY_KEYS, keys)
                .setHeader(DelegatingTransactionListener.HEADER_TX_ID, txId)
                .setHeader(DelegatingTransactionListener.HEADER_TOPIC, topic)
                .build();

        TransactionSendResult sendResult;
        try {
            sendResult = rocketMQTemplate.sendMessageInTransaction(topic, message, null);
        } catch (Throwable ex) {
            transactionListener.unregisterLocalTransaction(txId);
            log.error("[Producer] {} - transaction message delivery failed, topic: {}, keys: {}",
                    bizDesc, topic, keys, ex);
            throw ex;
        }

        if (sendResult.getSendStatus() != SendStatus.SEND_OK) {
            transactionListener.unregisterLocalTransaction(txId);
        }

        log.info("[Producer] {} - Transaction message sent result: {}, Message ID {}, Keys: " +
                        "{}", bizDesc, sendResult.getSendStatus(), sendResult.getLocalTransactionState(),
                sendResult.getMsgId(), keys);
    }
}
