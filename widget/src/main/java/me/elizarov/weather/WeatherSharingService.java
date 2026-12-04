package me.elizarov.weather;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Publication and expiry keep working when the passenger AppWidget is not installed. */
public final class WeatherSharingService extends JobService {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Work current;

    private static final class Work {
        volatile boolean cancelled;
        Future<?> future;
        void cancel() {
            cancelled = true;
            if (future != null) future.cancel(true);
        }
    }

    @Override public boolean onStartJob(JobParameters params) {
        Work work = new Work();
        current = work;
        work.future = executor.submit(() -> {
            try {
                WeatherSharing.update(this, System.currentTimeMillis(), () -> !work.cancelled && !Thread.currentThread().isInterrupted());
            } finally {
                main.post(() -> {
                    if (work.cancelled || current != work) return;
                    jobFinished(params, false);
                    WeatherSharing.scheduleNext(this);
                    if (WeatherSharing.permitted(this)) WeatherRepository.schedule(this);
                    WeatherRepository.notifyChanged(this);
                });
            }
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        if (current != null) current.cancel();
        return true;
    }

    @Override public void onDestroy() {
        if (current != null) current.cancel();
        executor.shutdownNow();
        super.onDestroy();
    }
}
