package com.mytv.lite.ui.adapter;

import android.content.Context;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.mytv.lite.Prefs;
import com.mytv.lite.R;
import com.mytv.lite.data.Channel;
import com.mytv.lite.data.EpgRepository;
import com.mytv.lite.ui.LogoLoader;
import com.mytv.lite.ui.Ui;

import java.util.ArrayList;
import java.util.List;

/**
 * 列表适配器集合，放在一起减少类文件数量（老设备 dex 也小一点）。
 */
public final class Adapters {

    private Adapters() {
    }

    public interface OnChannelAction {
        void onClick(Channel channel);

        void onLongClick(Channel channel);
    }

    // ---------------- 频道网格 ----------------

    public static class ChannelAdapter extends RecyclerView.Adapter<ChannelAdapter.VH> {

        private final List<Channel> items = new ArrayList<Channel>();
        private final OnChannelAction action;

        public ChannelAdapter(OnChannelAction action) {
            this.action = action;
        }

        public void submit(List<Channel> list) {
            items.clear();
            if (list != null) {
                items.addAll(list);
            }
            notifyDataSetChanged();
        }

        public List<Channel> items() {
            return items;
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_channel, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull final VH holder, int position) {
            final Channel c = items.get(position);
            holder.tvNo.setText(c.no());
            holder.tvName.setText(c.name);
            holder.tvFav.setVisibility(Prefs.isFavorite(c.standardName)
                    ? View.VISIBLE : View.GONE);

            EpgRepository.Programme now = EpgRepository.current(c);
            if (now != null) {
                holder.tvEpg.setText(now.title);
                holder.tvEpg.setVisibility(View.VISIBLE);
            } else {
                holder.tvEpg.setText("");
            }

            LogoLoader.load(holder.ivLogo, c);

            holder.itemView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (action != null) {
                        action.onClick(c);
                    }
                }
            });
            holder.itemView.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    if (action != null) {
                        action.onLongClick(c);
                    }
                    return true;
                }
            });
            holder.itemView.setOnKeyListener(new View.OnKeyListener() {
                @Override
                public boolean onKey(View v, int keyCode, KeyEvent event) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN
                            && (keyCode == KeyEvent.KEYCODE_MENU
                            || keyCode == KeyEvent.KEYCODE_INFO)) {
                        if (action != null) {
                            action.onLongClick(c);
                        }
                        return true;
                    }
                    return false;
                }
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class VH extends RecyclerView.ViewHolder {
            final TextView tvNo;
            final TextView tvName;
            final TextView tvEpg;
            final TextView tvFav;
            final android.widget.ImageView ivLogo;

            VH(View v) {
                super(v);
                tvNo = (TextView) v.findViewById(R.id.tvNo);
                tvName = (TextView) v.findViewById(R.id.tvName);
                tvEpg = (TextView) v.findViewById(R.id.tvEpg);
                tvFav = (TextView) v.findViewById(R.id.tvFav);
                ivLogo = (android.widget.ImageView) v.findViewById(R.id.ivLogo);
            }
        }
    }

    // ---------------- 分组列表 ----------------

    public static class GroupAdapter extends RecyclerView.Adapter<GroupAdapter.VH> {

        public static class Item {
            public String name = "";
            public int count;
            /** 已隐藏：仍在「全部频道」页灰着列出，方便再放出来；选台面板里不出现。 */
            public boolean hidden;
        }

        public interface OnGroupClick {
            void onGroupClick(int position);
        }

        /** 焦点移到某一组时回调，用来让右侧频道列表跟着走。 */
        public interface OnGroupFocus {
            void onGroupFocus(int position);
        }

        /** 分组上长按 OK：隐藏 / 显示这个组。 */
        public interface OnGroupLongClick {
            void onGroupLongClick(int position);
        }

        /** 排序模式结束（按 OK 或返回），外层据此恢复提示文案。 */
        public interface OnMoveFinish {
            void onMoveFinish();
        }

        private final List<Item> items = new ArrayList<Item>();
        private final OnGroupClick callback;
        private OnGroupFocus focusCallback;
        private OnGroupLongClick longClickCallback;
        private OnMoveFinish moveFinishCallback;
        private boolean moveMode;
        /** 长按刚弹过菜单，抬手那一下不要再当成一次点击。 */
        private long suppressClickAt;
        /** 上一次弹菜单的时刻：遥控器按住不放会一直发 repeat，别连着弹两次。 */
        private long lastLongClickAt;
        private int selected;
        private boolean large;

        public GroupAdapter(OnGroupClick callback) {
            this.callback = callback;
        }

        public void setOnGroupFocus(OnGroupFocus callback) {
            this.focusCallback = callback;
        }

        public void setOnGroupLongClick(OnGroupLongClick callback) {
            this.longClickCallback = callback;
        }

        public void setOnMoveFinish(OnMoveFinish callback) {
            this.moveFinishCallback = callback;
        }

        /** 排序模式：上下键直接搬动当前分组，OK / 返回结束。 */
        public void setMoveMode(boolean moveMode) {
            if (this.moveMode == moveMode) {
                return;
            }
            this.moveMode = moveMode;
            notifyDataSetChanged();
        }

        public boolean isMoveMode() {
            return moveMode;
        }

        /** 当前列表顺序，外层据此把顺序存进 Prefs。 */
        public List<Item> items() {
            return items;
        }

        /** 播放页的关怀模式会把这个列表一起放大。 */
        public void setLarge(boolean large) {
            if (this.large == large) {
                return;
            }
            this.large = large;
            notifyDataSetChanged();
        }

        public void submit(List<Item> list, int selected) {
            items.clear();
            if (list != null) {
                items.addAll(list);
            }
            this.selected = selected;
            notifyDataSetChanged();
        }

        public void setSelected(int index) {
            if (this.selected == index) {
                return;
            }
            int old = this.selected;
            this.selected = index;
            // 只重绑这两项：整表刷新会把焦点弄丢，遥控器上很致命
            if (old >= 0 && old < items.size()) {
                notifyItemChanged(old);
            }
            if (index >= 0 && index < items.size()) {
                notifyItemChanged(index);
            }
        }

        public int selected() {
            return selected;
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_group, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull final VH holder, final int position) {
            Item item = items.get(position);
            String text = item.hidden ? item.name + "（已隐藏）" : item.name;
            if (item.count > 0) {
                text = text + "  " + item.count;
            }
            holder.tv.setText(text);
            holder.tv.setSelected(position == selected);
            applySize(holder.tv);
            applyDim(holder.tv, item.hidden);
            holder.tv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    // 排序模式下 OK 是“结束移动”，不切换分组
                    if (moveMode || SystemClock.uptimeMillis() - suppressClickAt < 700) {
                        return;
                    }
                    if (callback != null) {
                        callback.onGroupClick(holder.getAdapterPosition());
                    }
                }
            });
            holder.tv.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean hasFocus) {
                    if (!hasFocus || focusCallback == null) {
                        return;
                    }
                    int position = holder.getAdapterPosition();
                    if (position != RecyclerView.NO_POSITION) {
                        focusCallback.onGroupFocus(position);
                    }
                }
            });
            holder.tv.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    return fireLongClick(holder);
                }
            });
            holder.tv.setOnKeyListener(new View.OnKeyListener() {
                @Override
                public boolean onKey(View v, int keyCode, KeyEvent event) {
                    if (event.getAction() != KeyEvent.ACTION_DOWN) {
                        return false;
                    }
                    if (moveMode) {
                        if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                            return moveAndFocus(holder, -1);
                        }
                        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                            return moveAndFocus(holder, 1);
                        }
                        if (isConfirmKey(keyCode) || keyCode == KeyEvent.KEYCODE_BACK) {
                            // OK / 返回：结束排序，顺序已经边移边存了
                            finishMove();
                            return true;
                        }
                        return false;
                    }
                    // 长按 OK 弹分组菜单；有些盒子的遥控器不发长按重复事件，菜单键也能进
                    if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_INFO) {
                        return fireLongClick(holder);
                    }
                    // 遥控器长按 OK 不像触屏那样走 performLongClick，只能自己看 repeatCount
                    if (event.getRepeatCount() == 1 && isConfirmKey(keyCode)) {
                        return fireLongClick(holder);
                    }
                    return false;
                }
            });
        }

        /** 与相邻项交换位置，供排序模式调用。 */
        public boolean move(int position, int delta) {
            int to = position + delta;
            if (position < 0 || position >= items.size() || to < 0 || to >= items.size()) {
                return false;
            }
            Item item = items.remove(position);
            items.add(to, item);
            selected = to;
            notifyItemMoved(position, to);
            return true;
        }

        private boolean moveAndFocus(VH holder, int delta) {
            int from = holder.getAdapterPosition();
            if (from == RecyclerView.NO_POSITION || !move(from, delta)) {
                return false;
            }
            final int target = from + delta;
            ViewParent parent = holder.itemView.getParent();
            if (parent instanceof RecyclerView) {
                final RecyclerView rv = (RecyclerView) parent;
                rv.post(new Runnable() {
                    @Override
                    public void run() {
                        RecyclerView.LayoutManager lm = rv.getLayoutManager();
                        if (lm == null) {
                            return;
                        }
                        View v = lm.findViewByPosition(target);
                        if (v != null) {
                            v.requestFocus();
                        }
                    }
                });
            }
            return true;
        }

        private void finishMove() {
            moveMode = false;
            notifyDataSetChanged();
            if (moveFinishCallback != null) {
                moveFinishCallback.onMoveFinish();
            }
        }

        private boolean fireLongClick(VH holder) {
            if (longClickCallback == null) {
                return false;
            }
            int position = holder.getAdapterPosition();
            if (position == RecyclerView.NO_POSITION) {
                return false;
            }
            long now = SystemClock.uptimeMillis();
            if (now - lastLongClickAt < 800) {
                // 按住不放时 repeatCount 会一路涨到很大，这里只认第一下
                return true;
            }
            lastLongClickAt = now;
            suppressClickAt = now;
            longClickCallback.onGroupLongClick(position);
            return true;
        }

        private static boolean isConfirmKey(int keyCode) {
            return keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER
                    || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
                    || keyCode == KeyEvent.KEYCODE_BUTTON_A;
        }

        /** 隐藏的组灰掉，一眼能看出它已经被收起来了。 */
        private void applyDim(TextView tv, boolean dimmed) {
            Context context = tv.getContext();
            if (dimmed) {
                tv.setTextColor(context.getResources().getColor(R.color.text_tertiary));
            } else {
                tv.setTextColor(androidx.core.content.ContextCompat.getColorStateList(
                        context, R.color.group_text));
            }
        }

        private void applySize(TextView tv) {
            Context context = tv.getContext();
            tv.setTextSize(large ? 19 : 15);
            int h = Ui.dp(context, large ? 16 : 14);
            tv.setPadding(h, Ui.dp(context, large ? 15 : 11), h,
                    Ui.dp(context, large ? 15 : 11));
            ViewGroup.LayoutParams lp = tv.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) lp).bottomMargin = Ui.dp(context, large ? 8 : 4);
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        public static class VH extends RecyclerView.ViewHolder {
            final TextView tv;

            VH(View v) {
                super(v);
                tv = (TextView) v;
            }
        }
    }

    // ---------------- 节目单 ----------------

    public static class ProgrammeAdapter extends RecyclerView.Adapter<ProgrammeAdapter.VH> {

        private final List<EpgRepository.Programme> items =
                new ArrayList<EpgRepository.Programme>();

        public void submit(List<EpgRepository.Programme> list) {
            items.clear();
            if (list != null) {
                items.addAll(list);
            }
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_programme, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            EpgRepository.Programme p = items.get(position);
            holder.tvTime.setText(Ui.time(p.start) + " - " + Ui.time(p.end));
            holder.tvTitle.setText(p.title);
            long now = System.currentTimeMillis();
            holder.tvLive.setVisibility(p.start <= now && p.end > now
                    ? View.VISIBLE : View.GONE);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class VH extends RecyclerView.ViewHolder {
            final TextView tvTime;
            final TextView tvTitle;
            final TextView tvLive;

            VH(View v) {
                super(v);
                tvTime = (TextView) v.findViewById(R.id.tvTime);
                tvTitle = (TextView) v.findViewById(R.id.tvTitle);
                tvLive = (TextView) v.findViewById(R.id.tvLive);
            }
        }
    }

    // ---------------- 播放器内频道列表 ----------------

    public static class PanelChannelAdapter extends RecyclerView.Adapter<PanelChannelAdapter.VH> {

        private final List<Channel> items = new ArrayList<Channel>();
        private final OnChannelAction action;
        private String currentKey;
        private boolean large;

        public PanelChannelAdapter(OnChannelAction action) {
            this.action = action;
        }

        /**
         * 关怀模式：行高与字号一起放大。遥控器按得慢、看得远，
         * 只放大字体不放大行高，反而更挤。
         */
        public void setLarge(boolean large) {
            if (this.large == large) {
                return;
            }
            this.large = large;
            notifyDataSetChanged();
        }

        public boolean isLarge() {
            return large;
        }

        public void submit(List<Channel> list, String currentKey) {
            items.clear();
            if (list != null) {
                items.addAll(list);
            }
            this.currentKey = currentKey;
            notifyDataSetChanged();
        }

        public int indexOf(String key) {
            for (int i = 0; i < items.size(); i++) {
                if (com.mytv.lite.data.ChannelAlias.key(items.get(i).standardName)
                        .equals(key)) {
                    return i;
                }
            }
            return 0;
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_panel_channel, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull final VH holder, int position) {
            final Channel c = items.get(position);
            boolean isCurrent = currentKey != null
                    && currentKey.equals(com.mytv.lite.data.ChannelAlias.key(c.standardName));
            holder.tvNo.setText(c.no());
            holder.tvName.setText(isCurrent ? "▶ " + c.name : c.name);
            holder.tvFav.setVisibility(Prefs.isFavorite(c.standardName)
                    ? View.VISIBLE : View.GONE);
            applySize(holder);
            holder.itemView.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (action != null) {
                        action.onClick(c);
                    }
                }
            });
            holder.itemView.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    if (action != null) {
                        action.onLongClick(c);
                    }
                    return true;
                }
            });
        }

        private void applySize(VH holder) {
            Context context = holder.itemView.getContext();
            holder.tvNo.setTextSize(large ? 18 : 11);
            holder.tvName.setTextSize(large ? 24 : 14);
            holder.tvFav.setTextSize(large ? 18 : 11);
            ViewGroup.LayoutParams lp = holder.itemView.getLayoutParams();
            if (lp == null) {
                return;
            }
            lp.height = Ui.dp(context, large ? 80 : 52);
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) lp).bottomMargin =
                        Ui.dp(context, large ? 8 : 4);
            }
            holder.itemView.setLayoutParams(lp);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        public static class VH extends RecyclerView.ViewHolder {
            final TextView tvNo;
            final TextView tvName;
            final TextView tvFav;

            VH(View v) {
                super(v);
                tvNo = (TextView) v.findViewById(R.id.tvNo);
                tvName = (TextView) v.findViewById(R.id.tvName);
                tvFav = (TextView) v.findViewById(R.id.tvFav);
            }
        }
    }
}
