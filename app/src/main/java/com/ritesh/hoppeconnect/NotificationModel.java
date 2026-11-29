package com.ritesh.hoppeconnect;

public class NotificationModel {
    public static final int TYPE_ANNOUNCEMENT = 0;
    public static final int TYPE_REPORT       = 1;
    public static final int TYPE_MY_REPORT    = 2;

    public String id;
    public String dbNotificationId;
    public String title;
    public String body;
    public String time;
    public String photoUrl;
    public String statusTag;
    public long timestampMs;
    public boolean isRead;
    public int type;

    public NotificationModel(String id, String title, String body,
                             String time, String photoUrl,
                             boolean isRead, int type) {
        this(id, "", title, body, time, 0L, photoUrl, isRead, type, "");
    }

    public NotificationModel(String id, String dbNotificationId, String title, String body,
                             String time, long timestampMs, String photoUrl,
                             boolean isRead, int type, String statusTag) {
        this.id = id;
        this.dbNotificationId = dbNotificationId != null ? dbNotificationId : "";
        this.title = title;
        this.body = body;
        this.time = time;
        this.timestampMs = timestampMs;
        this.photoUrl = photoUrl;
        this.isRead = isRead;
        this.type = type;
        this.statusTag = statusTag != null ? statusTag : "";
    }
}
