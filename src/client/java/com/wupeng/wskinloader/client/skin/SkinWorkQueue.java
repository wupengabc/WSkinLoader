package com.wupeng.wskinloader.client.skin;

import java.util.concurrent.Executor;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

final class SkinWorkQueue extends ThreadPoolExecutor {
    static final int LOCAL = 0;
    static final int NEARBY = 1;
    static final int VISIBLE = 2;
    static final int DISTANT = 3;
    private static final AtomicLong SEQUENCE = new AtomicLong();

    SkinWorkQueue(int threads, String name) {
        super(threads, threads, 0L, TimeUnit.MILLISECONDS, new PriorityBlockingQueue<Runnable>() {
            @Override
            public synchronized boolean offer(Runnable task) {
                return size() < 1024 && super.offer(task);
            }
        }, runnable -> {
            Thread thread = new Thread(runnable, name);
            thread.setDaemon(true);
            return thread;
        });
    }

    Executor at(int priority) {
        return action -> execute(new Work(priority, SEQUENCE.getAndIncrement(), action));
    }

    private record Work(int priority, long sequence, Runnable action) implements Runnable, Comparable<Work> {
        @Override
        public void run() {
            action.run();
        }

        @Override
        public int compareTo(Work other) {
            int order = Integer.compare(priority, other.priority);
            return order != 0 ? order : Long.compare(sequence, other.sequence);
        }
    }
}
