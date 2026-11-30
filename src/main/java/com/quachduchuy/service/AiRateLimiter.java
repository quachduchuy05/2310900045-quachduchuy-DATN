package com.quachduchuy.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Giới hạn số lần mỗi người (hoặc mỗi địa chỉ IP) được gọi AI trong một giờ,
 * để một người không dùng hết hạn mức API. Lưu trong bộ nhớ, khởi động lại thì đếm lại.
 */
@Component
public class AiRateLimiter {

    private static final int MAX_TRACKED_KEYS = 10_000;

    private final int maxPerHour;
    private final Map<String, Deque<Instant>> calls = new HashMap<>();

    public AiRateLimiter(@Value("${ai.max-calls-per-hour:20}") int maxPerHour) {
        this.maxPerHour = maxPerHour;
    }

    /** true nếu còn lượt (và tính luôn một lượt). */
    public synchronized boolean tryAcquire(String key) {
        Instant now = Instant.now();
        Instant cutoff = now.minus(Duration.ofHours(1));
        if (calls.size() >= MAX_TRACKED_KEYS) {
            calls.values().removeIf(d -> d.isEmpty() || d.peekLast().isBefore(cutoff));
        }
        Deque<Instant> recent = calls.computeIfAbsent(key, k -> new ArrayDeque<>());
        while (!recent.isEmpty() && recent.peekFirst().isBefore(cutoff)) {
            recent.pollFirst();
        }
        if (recent.size() >= maxPerHour) {
            return false;
        }
        recent.addLast(now);
        return true;
    }

    public synchronized void reset() {
        calls.clear();
    }
}
