package com.nageoffer.ai.reagent.framework.web;

import cn.hutool.core.util.StrUtil;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.nageoffer.ai.reagent.framework.context.UserContext;
import com.nageoffer.ai.reagent.framework.exception.ClientException;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBucket;
import org.redisson.api.RTopic;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;


/**
 * Cross-node cancel manager for streaming tasks.
 * <p>
 * Mechanism layer is engine-agnostic: system-side cancel updates the local registry
 * directly; user-initiated stop uses a Redis flag plus pub/sub so other nodes can
 * receive it. Engine-specific cleanup (emit events, abort upstream streams, etc.) is
 * injected via callbacks.
 */
@Slf4j
@Component
public class StreamTaskManager {
    private static final String CANCEL_TOPIC = "ragent:stream:cancel";
    private static final String CANCEL_KEY_PREFIX = "ragent:stream:cancel:";
    private static final String OWNER_KEY_PREFIX = "ragent:stream:owner:";
    private static final Duration CANCEL_TTL = Duration.ofMinutes(30);

    private static final String SYSTEM_REQUESTER = "__system__";

    private static final String PAYLOAD_SEPARATOR = "|";

    private final Cache<String, StreamTaskInfo> tasks = CacheBuilder.newBuilder()
            .expireAfterWrite(CANCEL_TTL)
            .maximumSize(10000)
            .build();

    private final RedissonClient redissonClient;
    private int listenerId = -1;

    public static Duration taskRetention() {
        return CANCEL_TTL;
    }

    public StreamTaskManager(RedissonClient redissonClient) {
        this.redissonClient = redissonClient;
    }


    @PostConstruct
    public void subscribe() {
        RTopic topic = redissonClient.getTopic(CANCEL_TOPIC);
        listenerId = topic.addListener(String.class, (channel, payload) -> {
            if (StrUtil.isBlank(payload)) {
                return;
            }
            int separator = payload.indexOf(PAYLOAD_SEPARATOR);
            String taskId = separator < 0 ? payload : payload.substring(0, separator);
            String requester = separator < 0 ? SYSTEM_REQUESTER : payload.substring(separator + 1);
            cancelLocal(taskId, requester);
        });
    }

    @PreDestroy
    public void unsubscribe() {
        if (listenerId == -1) {
            // already unsubscribed, return
            return;
        }
        redissonClient.getTopic(CANCEL_TOPIC).removeListener(listenerId);
    }

    public void register(String taskId, String ownerUserId, Runnable onCancelFinalizer) {
        StreamTaskInfo taskInfo = getOrCreate(taskId);
        taskInfo.ownerUserId = ownerUserId;
        taskInfo.finalizer = onCancelFinalizer;
        if (StrUtil.isNotBlank(ownerUserId)) {
            RBucket<String> owner = redissonClient.getBucket(ownerKey(taskId));
            owner.set(ownerUserId, CANCEL_TTL);
        }

        if (isTaskCancelledInRedis(taskId, taskInfo)) {
            runFinalizerOnce(taskId, taskInfo);
        }
    }

    public void bindHandle(String taskId, Runnable cancelAction) {
        StreamTaskInfo taskInfo = tasks.getIfPresent(taskId);
        if (taskInfo == null) {
            return;
        }
        taskInfo.cancelAction = cancelAction;
        if (taskInfo.cancelled.get() && cancelAction != null) {
            cancelAction.run();
        }
    }

    public boolean isCancelled(String taskId) {
        StreamTaskInfo info = tasks.getIfPresent(taskId);
        return info != null && info.cancelled.get();
    }

    public void cancel(String taskId) {
        cancelLocal(taskId, SYSTEM_REQUESTER);
    }

    public void cancelByUser(String taskId) {
        String requester = UserContext.requireUser().getUserId();
        // TODO: diff of RTopic and RBucket what's the diff there
        RBucket<String> owner = redissonClient.getBucket(ownerKey(taskId));
        String ownerUserId = owner.get();
        if (StrUtil.isNotBlank(ownerUserId) && !ownerUserId.equals(requester)) {
            log.warn("Refused stop stream task without permission, taskId: {}, owner: {}, " +
                    "invoker: {}", taskId, ownerUserId, requester);
            throw new ClientException("Task not exist or already finished");
        }
        publishCancel(taskId, requester);
    }

    private void publishCancel(String taskId, String requester) {
        // update Redis flag, then publish message
        RBucket<String> bucket = redissonClient.getBucket(cancelKey(taskId));
        bucket.set(requester, CANCEL_TTL);
        redissonClient.getTopic(CANCEL_TOPIC).publish(taskId + PAYLOAD_SEPARATOR + requester);
    }

    private boolean isTaskCancelledInRedis(String taskId, StreamTaskInfo taskInfo) {
        if (taskInfo.cancelled.get()) {
            return true;
        }
        RBucket<String> bucket = redissonClient.getBucket(cancelKey(taskId));
        String requester = bucket.get();
        if (requester == null) {
            return false;
        }
        if (isRequestDenied(taskInfo, requester)) {
            log.warn("Ignore non-owner set flag, taskId: {}, owner: {}, invoker: {}", taskId
                    , taskInfo.ownerUserId, requester);
            return false;
        }
        taskInfo.cancelled.set(true);
        return true;
    }

    private boolean isRequestDenied(StreamTaskInfo taskInfo, String requester) {
        if (SYSTEM_REQUESTER.equals(requester)) {
            return false;
        }
        return StrUtil.isBlank(taskInfo.ownerUserId) || !taskInfo.ownerUserId.equals(requester);
    }

    private void cancelLocal(String taskId, String requester) {
        StreamTaskInfo taskInfo = tasks.getIfPresent(taskId);
        if (taskInfo == null) {
            return;
        }

        if (isRequestDenied(taskInfo, requester)) {
            log.warn("Refused to cancel stream task without permission allocated, taskId: " +
                    "{}, owner: {}, invoker: {}", taskId, taskInfo.ownerUserId, requester);
            return;
        }

        if (!taskInfo.cancelled.compareAndSet(false, true)) {
            return;
        }

        Throwable failure = null;
        try {
            if (taskInfo.cancelAction != null) {
                taskInfo.cancelAction.run();
            }
        } catch (Throwable t) {
            failure = t;
        }
        try {
            if (taskInfo.finalizer != null) {
                runFinalizerOnce(taskId, taskInfo);
            }
        } catch (Throwable t) {
            if (failure == null) {
                failure = t;
            } else if (failure != t) {
                failure.addSuppressed(t);
            }
        }
        if (failure != null) {
            log.error("Failed to cancel stream task, taskId: {}, invoker: {}", taskId,
                    requester, failure);
        }
    }

    public void unregister(String taskId) {
        tasks.invalidate(taskId);
        redissonClient.getBucket(cancelKey(taskId)).deleteAsync();
        redissonClient.getBucket(ownerKey(taskId)).deleteAsync();
    }

    private void runFinalizerOnce(String taskId, StreamTaskInfo taskInfo) {
        if (!taskInfo.finalizerClaimed.compareAndSet(false, true)) {
            log.info("Stream task has already been finished, ignore re-execute, taskId: {}",
                    taskId);
            return;
        }
        taskInfo.finalizer.run();
    }

    @SneakyThrows
    private StreamTaskInfo getOrCreate(String taskId) {
        return tasks.get(taskId, StreamTaskInfo::new);
    }

    private String cancelKey(String taskId) {
        return CANCEL_KEY_PREFIX + taskId;
    }

    private String ownerKey(String taskId) {
        return OWNER_KEY_PREFIX + taskId;
    }

    private static final class StreamTaskInfo {
        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        private final AtomicBoolean finalizerClaimed = new AtomicBoolean(false);
        private volatile String ownerUserId;
        private volatile Runnable cancelAction;
        private volatile Runnable finalizer;
    }
}
