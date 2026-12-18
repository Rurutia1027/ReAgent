package com.nageoffer.ai.reagent.framework.trace;

/**
 * Trace support for stream nodes that span threads.
 * <p>
 * {@code @RagTraceNode} AOP alone only sees task submission ({@code runAsync}) in
 * streaming flows: the sync part (HTTP submit, first-packet wait) runs on the
 * caller thread, while the SSE read loop runs on a pool worker. This API lets
 * the caller open a cross-thread node and have SSE {@code onComplete} /
 * {@code onError} finish it on the other thread.
 */
public interface RagStreamTraceSupport {
    /**
     * Open a stream node on the caller thread: insert a RUNNING row and push {@code nodeId}
     * onto the current thread's {@code NODE_STACK} so nested sync children (e.g.
     * first-package) can resolve their parent.
     * <p>
     * The returned {@link StreamSpan} must call {@link StreamSpan#detach()} on the caller
     * thread before the sync section ends (pops {@code nodeId} from the stack). {@code
     * finish} is triggered later on the async thread.
     */
    StreamSpan beginStreamNode(String name, String type);

    interface StreamSpan {
        /**
         * Call when the caller-thread sync section ends: pop {@code nodeId} from {@code
         * NODE_STACK}. Does not finish the node.
         */
        void detach();

        /**
         * On the async thread: call from {@code onComplete}. CAS keep it idempotent.
         */
        void finishSuccess();

        /**
         * On the async thread: call from {@code onError}. CAS keeps it idempotent.
         */
        void finishError(Throwable error);

        /**
         * Cancel path: if the node is still RUNNING, close it as canceled so it does not
         * hang open.
         */
        void finishCancelledIfRunning();
    }

    /**
     * No-op span when tracing is disabled. Every method is a no-op.
     */
    StreamSpan NOOP_SPAN = new StreamSpan() {
        @Override
        public void detach() {

        }

        @Override
        public void finishSuccess() {

        }

        @Override
        public void finishError(Throwable error) {

        }

        @Override
        public void finishCancelledIfRunning() {

        }
    };
}
