package com.omni.pricing.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 算价结构化过滤轨迹记录器（支持并发子会话与确定性有序归并）。
 *
 * @author Omni-Stack Team
 */
public class RateFilterLogger {

    /** 单条算价追踪节点 */
    public record TraceEntry(
            int seq,
            String stage,
            String subSession,
            String decision,
            String detail) {
    }

    private final AtomicInteger seqGenerator;
    private final String subSessionName;
    private final List<TraceEntry> entries;

    /** 创建主会话轨迹记录器 */
    public RateFilterLogger() {
        this("MAIN", new AtomicInteger(0));
    }

    private RateFilterLogger(String subSessionName, AtomicInteger sharedSeq) {
        this.subSessionName = subSessionName;
        this.seqGenerator = sharedSeq;
        this.entries = new CopyOnWriteArrayList<>();
    }

    /** 记录一条轨迹 */
    public void log(String stage, String decision, String detail) {
        entries.add(new TraceEntry(seqGenerator.incrementAndGet(), stage, subSessionName, decision, detail));
    }

    /** 派生并发子会话（如多航段/特货就高分叉） */
    public RateFilterLogger fork(String subSession) {
        return new RateFilterLogger(subSession, this.seqGenerator);
    }

    /** 将子会话轨迹按序归并入主会话 */
    public void merge(RateFilterLogger child) {
        if (child == null || child == this) {
            return;
        }
        entries.addAll(child.entries);
    }

    /** 返回按全局序号严格排序后的只读轨迹列表 */
    public List<TraceEntry> snapshot() {
        List<TraceEntry> copy = new ArrayList<>(entries);
        copy.sort((a, b) -> Integer.compare(a.seq(), b.seq()));
        return Collections.unmodifiableList(copy);
    }
}
