package io.github.nirtv.home;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.os.Handler;
import android.os.Looper;

/** Once after each start of the device. As a job, the system lets it finish when no window of this app shows. */
public final class AfterStart extends JobService {
    private static final long LOOK_MS = 1000;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    public boolean onStartJob(final JobParameters job) {
        HomeWatch.afterStart(this);
        Setup.watch(this);
        handler.post(new Runnable() {
            /** The work above runs on its own threads and needs a while in any case. */
            private int left = 30;

            @Override
            public void run() {
                if (left-- > 0 || Setup.isWatching()) {
                    handler.postDelayed(this, LOOK_MS);
                } else {
                    jobFinished(job, false);
                }
            }
        });
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters job) {
        handler.removeCallbacksAndMessages(null);
        return true;
    }
}
