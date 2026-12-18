package com.nageoffer.ai.reagent.framework.mq.producer;

import com.nageoffer.ai.reagent.framework.mq.MessageWrapper;

/**
 * Callback for transactional-message checks. Register per topic on
 * {@link DelegatingTransactionListener}.
 *
 * <p>
 * The broker may send a check to any application instance, so implementations must decide
 * whether the local transaction committed by querying durable state (e.g. the DB) from the
 * message payload -- not from in-memory state.
 */
public interface TransactionChecker<T> {
    /**
     * Payload type inside {@link MessageWrapper}, used to deserialize the broker check
     * message before querying the DB.
     */
    Class<T> bodyType();

    /**
     * Check whether the local transaction has committed.
     *
     * @param message message wrapper with the business payload; extract IDs from it to query
     *                the DB for transaction outcome.
     * @return {@code true} if the local transaction committed (deliver the message);
     * {@code false} if it rolled back (drop the message).
     */
    boolean check(MessageWrapper<T> message);
}
