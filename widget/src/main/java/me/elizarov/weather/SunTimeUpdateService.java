package me.elizarov.weather;

import android.app.job.JobParameters;
import android.app.job.JobService;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class SunTimeUpdateService extends JobService {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private Work current;

    private static final class Work {
        volatile boolean cancelled;
        Future<?> future;

        void cancel() {
            cancelled = true;
            if (future != null) future.cancel(true);
        }
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        Work work = new Work();
        current = work;
        work.future = executor.submit(() -> {
            SunTimeSync.update(this, () -> !work.cancelled && !Thread.currentThread().isInterrupted());
            if (!work.cancelled) jobFinished(params, false);
        });
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        if (current != null) current.cancel();
        return true;
    }

    @Override
    public void onDestroy() {
        if (current != null) current.cancel();
        executor.shutdownNow();
        super.onDestroy();
    }
}
