package com.ritesh.hoppeconnect;

public class UserModel {
    public String id, name, email, username, status, joinDate;
    public String role, phone, location;
    public boolean emailVerified;
    public int reportCount;

    public UserModel(String id, String name, String email,
                     String username, String status, String joinDate, int reportCount) {
        this.id = id;
        this.name = name != null ? name : "Unknown";
        this.email = email != null ? email : "";
        this.username = username != null ? username : "";
        this.status = status != null ? status : "active";
        this.joinDate = joinDate != null ? joinDate : "";
        this.reportCount = reportCount;
        this.role = "user";
        this.phone = "";
        this.location = "";
        this.emailVerified = false;
    }
}