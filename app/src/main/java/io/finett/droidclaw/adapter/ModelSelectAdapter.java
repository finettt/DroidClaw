package io.finett.droidclaw.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import io.finett.droidclaw.R;
import io.finett.droidclaw.model.Model;

/**
 * Single-choice list of models for onboarding. Each row shows the model name
 * and id with a radio indicator; tapping a row selects it. The selected index
 * is tracked here so the list can restore a selection across re-submits.
 */
public class ModelSelectAdapter extends ListAdapter<Model, ModelSelectAdapter.ModelSelectViewHolder> {

    public interface OnModelSelectedListener {
        void onModelSelected(int index, Model model);
    }

    private static final DiffUtil.ItemCallback<Model> DIFF_CALLBACK = new DiffUtil.ItemCallback<Model>() {
        @Override
        public boolean areItemsTheSame(@NonNull Model oldItem, @NonNull Model newItem) {
            return oldItem.getId() != null && oldItem.getId().equals(newItem.getId());
        }

        @Override
        public boolean areContentsTheSame(@NonNull Model oldItem, @NonNull Model newItem) {
            return oldItem.getId() != null && oldItem.getId().equals(newItem.getId())
                    && oldItem.getName() != null && oldItem.getName().equals(newItem.getName());
        }
    };

    private OnModelSelectedListener listener;
    private int selectedIndex = -1;

    public ModelSelectAdapter() {
        super(DIFF_CALLBACK);
    }

    public void setOnModelSelectedListener(OnModelSelectedListener listener) {
        this.listener = listener;
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    /** Selects a row by index, updating the radio indicators. Out-of-range clears selection. */
    public void setSelectedIndex(int index) {
        int old = selectedIndex;
        selectedIndex = index;
        if (old >= 0 && old < getItemCount()) {
            notifyItemChanged(old);
        }
        if (index >= 0 && index < getItemCount()) {
            notifyItemChanged(index);
        }
    }

    @NonNull
    @Override
    public ModelSelectViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_model_select, parent, false);
        return new ModelSelectViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ModelSelectViewHolder holder, int position) {
        Model model = getItem(position);
        holder.bind(model, position == selectedIndex, position);
    }

    class ModelSelectViewHolder extends RecyclerView.ViewHolder {
        private final TextView nameText;
        private final TextView idText;
        private final RadioButton radio;

        ModelSelectViewHolder(@NonNull View itemView) {
            super(itemView);
            nameText = itemView.findViewById(R.id.text_model_name);
            idText = itemView.findViewById(R.id.text_model_id);
            radio = itemView.findViewById(R.id.radio_model_selected);

            itemView.setOnClickListener(v -> {
                int position = getAdapterPosition();
                if (position != RecyclerView.NO_POSITION) {
                    setSelectedIndex(position);
                    if (listener != null) {
                        listener.onModelSelected(position, getItem(position));
                    }
                }
            });
        }

        void bind(Model model, boolean selected, int position) {
            nameText.setText(model.getName());
            String id = model.getId();
            idText.setText(id != null ? id : "");
            idText.setVisibility(id != null && !id.isEmpty() && !id.equals(model.getName())
                    ? View.VISIBLE : View.GONE);
            radio.setChecked(selected);
        }
    }
}
