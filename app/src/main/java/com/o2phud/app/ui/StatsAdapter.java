package com.o2phud.app.ui;

import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.materialswitch.MaterialSwitch;
import com.o2phud.app.Metric;
import com.o2phud.app.R;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class StatsAdapter extends RecyclerView.Adapter<StatsAdapter.VH> {
    public interface Listener {
        void onToggle(Metric metric, boolean checked);
        void onOrderChanged(List<Metric> order);
        void onStartDrag(RecyclerView.ViewHolder holder);
        void onGridFull();
    }

    private final Listener listener;
    private final List<Metric> items = new ArrayList<>();
    private final Set<Metric> selected = new LinkedHashSet<>();
    private int capacity = 6;

    public StatsAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setData(List<Metric> order, Set<Metric> selected, int capacity) {
        items.clear();
        items.addAll(order);
        this.selected.clear();
        this.selected.addAll(selected);
        this.capacity = capacity;
        notifyDataSetChanged();
    }

    public void setCapacity(int capacity) {
        this.capacity = capacity;
        notifyDataSetChanged();
    }

    public List<Metric> getOrder() {
        return new ArrayList<>(items);
    }

    public Set<Metric> getSelected() {
        return new LinkedHashSet<>(selected);
    }

    public void move(int from, int to) {
        Metric m = items.remove(from);
        items.add(to, m);
        notifyItemMoved(from, to);
        listener.onOrderChanged(new ArrayList<>(items));
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_metric, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH holder, int position) {
        Metric metric = items.get(position);
        holder.name.setText(metric.label);
        holder.desc.setText(metric.description);
        holder.sw.setOnCheckedChangeListener(null);
        holder.sw.setChecked(selected.contains(metric));
        holder.sw.setOnCheckedChangeListener((button, checked) -> {
            if (checked && !selected.contains(metric) && selected.size() >= capacity) {
                button.setChecked(false);
                listener.onGridFull();
                return;
            }
            if (checked) selected.add(metric); else selected.remove(metric);
            listener.onToggle(metric, checked);
        });
        holder.drag.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                listener.onStartDrag(holder);
            }
            return false;
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class VH extends RecyclerView.ViewHolder {
        final TextView name;
        final TextView desc;
        final MaterialSwitch sw;
        final ImageView drag;

        VH(@NonNull View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.metricName);
            desc = itemView.findViewById(R.id.metricDesc);
            sw = itemView.findViewById(R.id.metricSwitch);
            drag = itemView.findViewById(R.id.dragHandle);
        }
    }
}
