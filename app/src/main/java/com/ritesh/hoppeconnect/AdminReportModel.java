package com.ritesh.hoppeconnect;

public class AdminReportModel {
    public String id, name, age, gender, location, status;
    public String reportedBy, reporterName, contact, photoFileId, description, createdAt;

    public AdminReportModel(String id, String name, String age, String gender,
                            String location, String status, String reportedBy,
                            String reporterName, String contact,
                            String photoFileId, String description, String createdAt) {
        this.id           = id;
        this.name         = name         != null ? name         : "Unknown";
        this.age          = age          != null ? age          : "—";
        this.gender       = gender       != null ? gender       : "—";
        this.location     = location     != null ? location     : "—";
        this.status       = status       != null ? status       : "pending";
        this.reportedBy   = reportedBy   != null ? reportedBy   : "";
        this.reporterName = reporterName != null ? reporterName : "Unknown";
        this.contact      = contact      != null ? contact      : "—";
        this.photoFileId  = photoFileId  != null ? photoFileId  : "";
        this.description  = description  != null ? description  : "";
        this.createdAt    = createdAt    != null ? createdAt    : "";
    }
}