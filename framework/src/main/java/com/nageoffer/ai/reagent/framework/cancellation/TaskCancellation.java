package com.nageoffer.ai.reagent.framework.cancellation;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.concurrent.CancellationException;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TaskCancellation {
    public static boolean isCancelled() {
        return Thread.currentThread().isInterrupted();
    }

    public static boolean isCancellation(Throwable error) {
        if (isCancelled()) {
            return true;
        }
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (current instanceof InterruptedException || current instanceof CancellationException) {
                return true;
            }
        }
        return false;
    }

    public static CancellationException asCancellation(Throwable cause) {
        for (Throwable current = cause; current != null; current = current.getCause()) {
            if (current instanceof InterruptedException) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        if (cause instanceof CancellationException cancellation) {
            return cancellation;
        }

        CancellationException cancellation = new CancellationException("Task cancelled");
        if (cause != null) {
            cancellation.initCause(cause);
        }
        return cancellation;
    }
}
