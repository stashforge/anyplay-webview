package dev.anyplay.webview;
import android.os.ParcelFileDescriptor;
import dev.anyplay.webview.IWorkerCallback;

oneway interface IWorker {
    void connect(long epoch, String profile, IWorkerCallback callback);
    void execute(String sessionId, String jobId, long generation, String profile, boolean mediated,
                 in ParcelFileDescriptor script, IWorkerCallback callback);
    void reply(String jobId, long generation, in ParcelFileDescriptor data);
    void shutdown();
}
