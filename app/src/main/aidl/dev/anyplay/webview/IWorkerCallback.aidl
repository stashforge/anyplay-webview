package dev.anyplay.webview;
import android.os.ParcelFileDescriptor;

// Synchronous delivery preserves Binder.getCallingPid() for worker validation.
// Handlers only enqueue work and return; they must not wait for pipe contents.
interface IWorkerCallback {
    void ready(long epoch);
    void capabilities(boolean nativeProfiles);
    void verification(String jobId, long generation, String ticket, String host);
    void request(String jobId, long generation, in ParcelFileDescriptor data);
    void result(String jobId, long generation, String status, in ParcelFileDescriptor data);
}
