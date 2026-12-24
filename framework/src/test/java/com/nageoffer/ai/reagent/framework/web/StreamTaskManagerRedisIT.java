/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.nageoffer.ai.reagent.framework.web;

import com.nageoffer.ai.reagent.framework.context.LoginUser;
import com.nageoffer.ai.reagent.framework.context.UserContext;
import com.nageoffer.ai.reagent.framework.exception.ClientException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.Redisson;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * StreamTaskManager Redis integration tests against a real Redisson client and
 * Testcontainers Redis. Covers owner persistence, user-stop broadcast, cross-node
 * cancel, pre-planted marker review, and unregister cleanup.
 * {@code mvn test} skips this class; {@code mvn verify} runs it through Failsafe and needs Docker.
 */
@Testcontainers
class StreamTaskManagerRedisIT {

    private static final String OWNER_ID = "u-owner";
    private static final String OTHER_ID = "u-other";
    private static final String CANCEL_TOPIC = "ragent:stream:cancel";
    private static final Duration WAIT = Duration.ofSeconds(10);

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    private final List<RedissonClient> clients = new ArrayList<>();
    private final List<StreamTaskManager> managers = new ArrayList<>();

    private RedissonClient redis;
    private StreamTaskManager node;

    @BeforeEach
    void setUp() {
        redis = newClient();
        node = newManager(redis);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
        for (StreamTaskManager manager : managers) {
            manager.unsubscribe();
        }
        managers.clear();
        for (RedissonClient client : clients) {
            client.shutdown();
        }
        clients.clear();
    }

    @Test
    void registerWritesOwnerKeyToRedis() {
        String taskId = newTaskId();

        node.register(taskId, OWNER_ID, () -> {
        });

        RBucket<String> owner = redis.getBucket(ownerKey(taskId));
        assertThat(owner.get()).isEqualTo(OWNER_ID);
        assertThat(owner.remainTimeToLive()).isPositive();
    }

    @Test
    void ownerCancelPublishesAndRunsLocalFinalizer() throws Exception {
        String taskId = newTaskId();
        CountDownLatch finalized = new CountDownLatch(1);
        AtomicInteger interrupted = new AtomicInteger();
        node.register(taskId, OWNER_ID, finalized::countDown);
        node.bindHandle(taskId, interrupted::incrementAndGet);
        login(OWNER_ID);

        node.cancelByUser(taskId);

        assertThat(finalized.await(WAIT.toSeconds(), TimeUnit.SECONDS)).isTrue();
        assertThat(interrupted.get()).isOne();
        assertThat(node.isCancelled(taskId)).isTrue();
        assertThat(redis.<String>getBucket(cancelKey(taskId)).get()).isEqualTo(OWNER_ID);
    }

    @Test
    void nonOwnerCancelIsRejectedAndLeavesNoRedisMarker() {
        String taskId = newTaskId();
        AtomicInteger finalized = new AtomicInteger();
        node.register(taskId, OWNER_ID, finalized::incrementAndGet);
        login(OTHER_ID);

        assertThatThrownBy(() -> node.cancelByUser(taskId))
                .isInstanceOf(ClientException.class);

        assertThat(finalized.get()).isZero();
        assertThat(node.isCancelled(taskId)).isFalse();
        assertThat(redis.getBucket(cancelKey(taskId)).isExists()).isFalse();
        assertThat(redis.<String>getBucket(ownerKey(taskId)).get()).isEqualTo(OWNER_ID);
    }

    @Test
    void cancelOnOneNodeReachesTaskOwnerOnAnotherNode() throws Exception {
        String taskId = newTaskId();
        StreamTaskManager ownerNode = node;
        StreamTaskManager stopperNode = newManager(newClient());

        CountDownLatch finalized = new CountDownLatch(1);
        AtomicInteger interrupted = new AtomicInteger();
        ownerNode.register(taskId, OWNER_ID, finalized::countDown);
        ownerNode.bindHandle(taskId, interrupted::incrementAndGet);

        login(OWNER_ID);
        stopperNode.cancelByUser(taskId);

        assertThat(finalized.await(WAIT.toSeconds(), TimeUnit.SECONDS)).isTrue();
        assertThat(interrupted.get()).isOne();
        assertThat(ownerNode.isCancelled(taskId)).isTrue();
    }

    @Test
    void ownerMarkerPlantedBeforeRegisterRunsFinalizer() {
        String taskId = newTaskId();
        redis.<String>getBucket(cancelKey(taskId)).set(OWNER_ID, Duration.ofMinutes(30));
        AtomicInteger finalized = new AtomicInteger();

        node.register(taskId, OWNER_ID, finalized::incrementAndGet);

        assertThat(finalized.get()).isOne();
        assertThat(node.isCancelled(taskId)).isTrue();
    }

    @Test
    void foreignMarkerPlantedBeforeRegisterIsIgnored() {
        String taskId = newTaskId();
        redis.<String>getBucket(cancelKey(taskId)).set(OTHER_ID, Duration.ofMinutes(30));
        AtomicInteger finalized = new AtomicInteger();

        node.register(taskId, OWNER_ID, finalized::incrementAndGet);

        assertThat(finalized.get()).isZero();
        assertThat(node.isCancelled(taskId)).isFalse();
    }

    @Test
    void legacyBroadcastWithoutRequesterCancelsAsSystem() throws Exception {
        String taskId = newTaskId();
        CountDownLatch finalized = new CountDownLatch(1);
        node.register(taskId, OWNER_ID, finalized::countDown);

        redis.getTopic(CANCEL_TOPIC).publish(taskId);

        assertThat(finalized.await(WAIT.toSeconds(), TimeUnit.SECONDS)).isTrue();
        assertThat(node.isCancelled(taskId)).isTrue();
    }

    @Test
    void broadcastFromNonOwnerDoesNotCancel() throws Exception {
        String taskId = newTaskId();
        AtomicInteger finalized = new AtomicInteger();
        node.register(taskId, OWNER_ID, finalized::incrementAndGet);

        redis.getTopic(CANCEL_TOPIC).publish(taskId + "|" + OTHER_ID);
        TimeUnit.MILLISECONDS.sleep(800);

        assertThat(finalized.get()).isZero();
        assertThat(node.isCancelled(taskId)).isFalse();
    }

    @Test
    void localCancelDoesNotWriteRedisCancelMarker() {
        String taskId = newTaskId();
        AtomicInteger finalized = new AtomicInteger();
        node.register(taskId, OWNER_ID, finalized::incrementAndGet);
        node.bindHandle(taskId, () -> {
        });

        node.cancel(taskId);

        assertThat(finalized.get()).isOne();
        assertThat(node.isCancelled(taskId)).isTrue();
        assertThat(redis.getBucket(cancelKey(taskId)).isExists()).isFalse();
    }

    @Test
    void bindHandleAfterCancelRunsImmediately() {
        String taskId = newTaskId();
        AtomicInteger interrupted = new AtomicInteger();
        node.register(taskId, OWNER_ID, () -> {
        });

        node.cancel(taskId);
        node.bindHandle(taskId, interrupted::incrementAndGet);

        assertThat(interrupted.get()).isOne();
        assertThat(node.isCancelled(taskId)).isTrue();
    }

    @Test
    void unregisterDeletesOwnerAndCancelKeys() {
        String taskId = newTaskId();
        node.register(taskId, OWNER_ID, () -> {
        });
        redis.<String>getBucket(cancelKey(taskId)).set(OWNER_ID, Duration.ofMinutes(30));

        node.unregister(taskId);

        awaitKeyGone(ownerKey(taskId));
        awaitKeyGone(cancelKey(taskId));
        assertThat(node.isCancelled(taskId)).isFalse();
    }

    private RedissonClient newClient() {
        Config config = new Config();
        config.useSingleServer()
                .setAddress("redis://" + REDIS.getHost() + ":" + REDIS.getMappedPort(6379));
        RedissonClient client = Redisson.create(config);
        clients.add(client);
        return client;
    }

    private StreamTaskManager newManager(RedissonClient client) {
        StreamTaskManager manager = new StreamTaskManager(client);
        manager.subscribe();
        managers.add(manager);
        return manager;
    }

    private static void login(String userId) {
        UserContext.set(LoginUser.builder().userId(userId).build());
    }

    private static String newTaskId() {
        return "t-" + UUID.randomUUID();
    }

    private static String cancelKey(String taskId) {
        return "ragent:stream:cancel:" + taskId;
    }

    private static String ownerKey(String taskId) {
        return "ragent:stream:owner:" + taskId;
    }

    private void awaitKeyGone(String key) {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline) {
            if (!redis.getBucket(key).isExists()) {
                return;
            }
            try {
                TimeUnit.MILLISECONDS.sleep(50);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new AssertionError("interrupted while waiting for Redis key to disappear: " + key, ex);
            }
        }
        assertThat(redis.getBucket(key).isExists()).isFalse();
    }
}
