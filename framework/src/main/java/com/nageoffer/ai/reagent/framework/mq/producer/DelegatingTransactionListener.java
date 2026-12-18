package com.nageoffer.ai.reagent.framework.mq.producer;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nageoffer.ai.reagent.framework.mq.MessageWrapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.RocketMQTransactionListener;
import org.apache.rocketmq.spring.core.RocketMQLocalTransactionListener;
import org.apache.rocketmq.spring.core.RocketMQLocalTransactionState;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.Message;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;

@Slf4j
@RocketMQTransactionListener
public class DelegatingTransactionListener implements RocketMQLocalTransactionListener {
    static final String HEADER_TX_ID = "TRANSACTION_CONTEXT_ID";
    static final String HEADER_TOPIC = "TRANSACTION_TOPIC";

    /**
     * Local-transaction logic, per message; valid only on this instance.
     * <ul>
     *   <li>key — {@code txId} (UUID put in {@code HEADER_TX_ID} when sending)</li>
     *   <li>value — {@code Consumer} that runs the local DB work after half-message send</li>
     * </ul>
     */
    private final ConcurrentMap<String, Consumer<Object>> localTransactionMap =
            new ConcurrentHashMap<>();

    /**
     * Transaction-check logic, per topic; available on every instance
     * (registered via Spring beans, e.g. {@code @PostConstruct → registerChecker}).
     * <ul>
     *   <li>key — topic name (same string as {@code HEADER_TOPIC} / {@code @Value} topic)</li>
     *   <li>value — {@link TransactionChecker} that queries the DB on broker check</li>
     * </ul>
     */
    private final ConcurrentMap<String, TransactionChecker<?>> checkerMap =
            new ConcurrentHashMap<>();

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private ObjectMapper objectMapper;

    public void registerLocalTransaction(String txId, Consumer<Object> localTransaction) {
        localTransactionMap.put(txId, localTransaction);
    }

    void unregisterLocalTransaction(String txId) {
        localTransactionMap.remove(txId);
    }

    public void registerChecker(String topic, TransactionChecker<?> checker) {
        checkerMap.put(topic, checker);
    }

    @Override
    public RocketMQLocalTransactionState executeLocalTransaction(final Message message,
                                                                 final Object arg) {
        String txId = (String) message.getHeaders().get(HEADER_TX_ID);
        Consumer<Object> localTransaction = txId != null ? localTransactionMap.remove(txId)
                : null;
        if (localTransaction == null) {
            log.error("[Transaction Message] cannot find local transaction logic, txId={}",
                    txId);
            return RocketMQLocalTransactionState.ROLLBACK;
        }

        try {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> localTransaction.accept(arg));
            return RocketMQLocalTransactionState.COMMIT;
        } catch (Exception e) {
            log.error("[Transaction Message] local transaction execute failed, txId={}",
                    txId, e);
            return RocketMQLocalTransactionState.ROLLBACK;
        }
    }

    @Override
    public RocketMQLocalTransactionState checkLocalTransaction(final Message message) {
        String topic = (String) message.getHeaders().get(HEADER_TOPIC);
        TransactionChecker<?> checker = topic != null ? checkerMap.get(topic) : null;
        if (checker == null) {
            log.warn("[Transaction Message] cannot find topic = {} corresponding checker, " +
                    "return ROLLBACK in default", topic);
            return RocketMQLocalTransactionState.ROLLBACK;
        }
        try {
            boolean commited = check(checker, (byte[]) message.getPayload());
            RocketMQLocalTransactionState state = commited
                    ? RocketMQLocalTransactionState.COMMIT
                    : RocketMQLocalTransactionState.ROLLBACK;
            log.info("[Transaction Message] query result: topic={}, state={}", topic, state);
            return state;
        } catch (Exception e) {
            log.error("[Transaction Message] exception detected, topic = {}", topic, e);
            return RocketMQLocalTransactionState.UNKNOWN;
        }
    }

    private <T> boolean check(TransactionChecker<T> checker, byte[] payload) throws IOException {
        JavaType messageType = objectMapper.getTypeFactory()
                .constructParametricType(MessageWrapper.class, checker.bodyType());
        MessageWrapper<T> wrapper = objectMapper.readValue(payload, messageType);
        return checker.check(wrapper);
    }
}
