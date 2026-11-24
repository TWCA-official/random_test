package rndtest;

import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;

/**
 * Worker threads of the common pool (parallel streams) at the lowest priority, so that the searches and
 * SP 800-22 give way to interactive programs such as a browser, yet use every idle processor.
 * Installed by Main through java.util.concurrent.ForkJoinPool.common.threadFactory.
 */
public final class LowPriorityThreads implements ForkJoinPool.ForkJoinWorkerThreadFactory {

    @Override
    public ForkJoinWorkerThread newThread(ForkJoinPool pool) {
        ForkJoinWorkerThread t = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    }
}
