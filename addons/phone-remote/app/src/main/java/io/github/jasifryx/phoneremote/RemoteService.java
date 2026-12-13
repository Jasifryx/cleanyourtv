package io.github.jasifryx.phoneremote;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;

/**
 * The page's server lives here: the system keeps an enabled accessibility service running and starts it again after
 * a reboot, and it is what lets the page send the d-pad and Back and open apps from the background. It listens to no
 * events and reads nothing on screen.
 */
public class RemoteService extends AccessibilityService {
    static volatile boolean running;
    private Server server;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        running = true;
        server = new Server(this);
        server.start();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        stop();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        stop();
        super.onDestroy();
    }

    private void stop() {
        running = false;
        if (server != null) server.stop();
        server = null;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }
}
