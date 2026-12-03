package home.phonelock;

import android.service.notification.NotificationListenerService;

/**
 * Exists only so the lock app may see which apps are playing music or video: Android shows the active media
 * sessions only to an enabled notification listener ({@link MediaPlayback}). It is enabled once over adb at
 * setup. It overrides none of the notification callbacks, so the notifications themselves are never read.
 */
public class MediaWatch extends NotificationListenerService {}
