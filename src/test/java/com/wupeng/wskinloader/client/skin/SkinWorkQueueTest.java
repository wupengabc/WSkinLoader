package com.wupeng.wskinloader.client.skin;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkinWorkQueueTest {
    @Test
    void ordersWaitingWorkByVisibilityAndPreservesOrderWithinAPriority() throws InterruptedException {
        var queue = new SkinWorkQueue(1, "skin-work-queue-test");
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var completed = new LinkedBlockingQueue<String>();
        try {
            queue.at(SkinWorkQueue.DISTANT).execute(() -> {
                entered.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            queue.at(SkinWorkQueue.DISTANT).execute(() -> completed.add("distant"));
            queue.at(SkinWorkQueue.VISIBLE).execute(() -> completed.add("first face"));
            queue.at(SkinWorkQueue.VISIBLE).execute(() -> completed.add("second face"));
            queue.at(SkinWorkQueue.LOCAL).execute(() -> completed.add("local"));
            queue.at(SkinWorkQueue.NEARBY).execute(() -> completed.add("nearby"));
            release.countDown();
            queue.shutdown();
            assertTrue(queue.awaitTermination(5, TimeUnit.SECONDS));
            assertEquals(List.of("local", "nearby", "first face", "second face", "distant"), List.copyOf(completed));
        } finally {
            release.countDown();
            queue.shutdownNow();
        }
    }
}
