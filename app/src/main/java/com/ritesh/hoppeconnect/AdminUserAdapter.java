package com.ritesh.hoppeconnect;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;

import java.util.List;
import java.util.Locale;

public class AdminUserAdapter extends RecyclerView.Adapter<AdminUserAdapter.VH> {

    public interface Listener {
        void onSuspend(UserModel u, int pos);
        void onActivate(UserModel u, int pos);
        default void onManageUser(UserModel u, int pos) {}
    }

    private final List<UserModel> items;
    private final Listener listener;

    public AdminUserAdapter(List<UserModel> items, Listener listener) {
        this.items = items;
        this.listener = listener;
    }

    @NonNull @Override
    public VH onCreateViewHolder(@NonNull ViewGroup p, int t) {
        return new VH(LayoutInflater.from(p.getContext())
                .inflate(R.layout.item_admin_user_row, p, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int pos) {
        UserModel u = items.get(pos);
        h.tvName.setText(u.name + (u.emailVerified ? "  ✓" : ""));
        h.tvEmail.setText(u.email + (u.phone != null && !u.phone.isEmpty() ? "  •  " + u.phone : ""));
        h.tvReportCount.setText(u.reportCount + " report(s)  •  Joined " + u.joinDate);

        String role = (u.role != null && !u.role.isEmpty()) ? u.role.toUpperCase(Locale.ROOT) : "USER";
        if (h.tvRole != null) {
            h.tvRole.setText(role);
            int roleColor = "ADMIN".equals(role)
                    ? Color.parseColor("#6A1B9A")
                    : ("POLICE".equals(role) ? Color.parseColor("#1565C0") : Color.parseColor("#455A64"));
            h.tvRole.setBackgroundTintList(ColorStateList.valueOf(roleColor));
        }

        boolean suspended = "suspended".equalsIgnoreCase(u.status) || "blocked".equalsIgnoreCase(u.status);
        h.tvStatus.setText(suspended ? "Suspended" : "Active");
        int statusColor = suspended ? Color.parseColor("#EF5350") : Color.parseColor("#4CAF50");
        h.tvStatus.setBackgroundTintList(ColorStateList.valueOf(statusColor));
        h.tvStatus.setTextColor(Color.WHITE);

        if (suspended) {
            h.btnAction.setText("Activate");
            h.btnAction.setStrokeColor(ColorStateList.valueOf(Color.parseColor("#4CAF50")));
            h.btnAction.setTextColor(Color.parseColor("#4CAF50"));
            h.btnAction.setOnClickListener(v -> listener.onActivate(u, h.getAdapterPosition()));
        } else {
            h.btnAction.setText("Suspend");
            h.btnAction.setStrokeColor(ColorStateList.valueOf(Color.parseColor("#EF5350")));
            h.btnAction.setTextColor(Color.parseColor("#EF5350"));
            h.btnAction.setOnClickListener(v -> listener.onSuspend(u, h.getAdapterPosition()));
        }

        if (h.btnManage != null) {
            h.btnManage.setOnClickListener(v -> listener.onManageUser(u, h.getAdapterPosition()));
        }
        h.itemView.setOnClickListener(v -> listener.onManageUser(u, h.getAdapterPosition()));
    }

    @Override public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        TextView tvName, tvEmail, tvReportCount, tvStatus, tvRole;
        MaterialButton btnAction, btnManage;
        VH(View v) {
            super(v);
            tvName        = v.findViewById(R.id.tv_user_name);
            tvEmail       = v.findViewById(R.id.tv_user_email);
            tvReportCount = v.findViewById(R.id.tv_user_report_count);
            tvStatus      = v.findViewById(R.id.tv_user_status);
            tvRole        = v.findViewById(R.id.tv_user_role);
            btnAction     = v.findViewById(R.id.btn_user_action);
            btnManage     = v.findViewById(R.id.btn_user_manage);
        }
    }
}
