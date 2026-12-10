package com.mytv.lite.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.mytv.lite.R;
import com.mytv.lite.data.Channel;
import com.mytv.lite.data.ChannelGroup;
import com.mytv.lite.ui.adapter.Adapters;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * 播放页频道面板改成两级后的分组取数逻辑：
 * 第一层「全部频道 / 收藏 / 各分组」，第二层才是这个分组里的频道。
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 19, qualifiers = "w1280dp-h720dp-mdpi")
public class PanelGroupTest {

    private List<Channel> all() {
        List<Channel> out = new ArrayList<Channel>();
        out.add(new Channel("CCTV-1"));
        out.add(new Channel("CCTV-5"));
        out.add(new Channel("湖南卫视"));
        out.add(new Channel("东方卫视"));
        return out;
    }

    private List<ChannelGroup> groups() {
        List<Channel> all = all();
        ChannelGroup cctv = new ChannelGroup("央视");
        cctv.channels.add(all.get(0));
        cctv.channels.add(all.get(1));
        ChannelGroup ws = new ChannelGroup("卫视");
        ws.channels.add(all.get(2));
        ws.channels.add(all.get(3));
        List<ChannelGroup> list = new ArrayList<ChannelGroup>();
        list.add(cctv);
        list.add(ws);
        return list;
    }

    @Test
    public void allGroupShouldReturnEverything() {
        List<Channel> out = PlayerActivity.channelsForGroup("全部频道", all(),
                new ArrayList<Channel>(), groups());
        assertEquals(4, out.size());
    }

    @Test
    public void nullGroupShouldFallBackToAll() {
        List<Channel> out = PlayerActivity.channelsForGroup(null, all(),
                new ArrayList<Channel>(), groups());
        assertEquals("分组名为空时按「全部频道」处理", 4, out.size());
    }

    @Test
    public void namedGroupShouldReturnOnlyItsChannels() {
        List<Channel> out = PlayerActivity.channelsForGroup("央视", all(),
                new ArrayList<Channel>(), groups());
        assertEquals(2, out.size());
        assertEquals("CCTV-1", out.get(0).name);
        assertEquals("CCTV-5", out.get(1).name);
    }

    @Test
    public void favoriteGroupShouldUseFavoriteList() {
        List<Channel> fav = new ArrayList<Channel>();
        fav.add(all().get(2));
        List<Channel> out = PlayerActivity.channelsForGroup("收藏", all(), fav, groups());
        assertEquals(1, out.size());
        assertEquals("湖南卫视", out.get(0).name);
    }

    @Test
    public void unknownGroupShouldBeEmptyInsteadOfEverything() {
        List<Channel> out = PlayerActivity.channelsForGroup("不存在的组", all(),
                new ArrayList<Channel>(), groups());
        assertTrue("分组对不上时不能把全部频道倒出来", out.isEmpty());
    }

    @Test
    public void nullCollectionsShouldNotCrash() {
        assertTrue(PlayerActivity.channelsForGroup("央视", null, null, null).isEmpty());
        assertEquals(0, PlayerActivity.channelsForGroup("全部频道", null, null, null).size());
    }

    @Test
    public void panelShouldHaveGroupAndChannelLists() {
        ActivityController<PlayerActivity> controller =
                Robolectric.buildActivity(PlayerActivity.class).setup();
        PlayerActivity activity = controller.get();
        assertNotNull("面板容器丢了", activity.findViewById(R.id.channelPanel));
        assertNotNull("第一层分组列表没接上", activity.findViewById(R.id.rvPanelGroups));
        assertNotNull("第二层频道列表没接上", activity.findViewById(R.id.rvPanel));
        controller.pause().stop().destroy();
    }

    @Test
    public void groupAdapterShouldGrowInCareMode() {
        Adapters.GroupAdapter adapter = new Adapters.GroupAdapter(null);
        Adapters.GroupAdapter.Item item = new Adapters.GroupAdapter.Item();
        item.name = "央视";
        item.count = 12;
        List<Adapters.GroupAdapter.Item> items = new ArrayList<Adapters.GroupAdapter.Item>();
        items.add(item);
        adapter.submit(items, 0);

        FrameLayout parent = new FrameLayout(RuntimeEnvironment.getApplication());
        Adapters.GroupAdapter.VH normal = adapter.onCreateViewHolder(parent, 0);
        adapter.bindViewHolder(normal, 0);
        TextView tv = (TextView) normal.itemView;
        assertEquals(15f, tv.getTextSize(), 0.5f);

        adapter.setLarge(true);
        Adapters.GroupAdapter.VH large = adapter.onCreateViewHolder(parent, 0);
        adapter.bindViewHolder(large, 0);
        assertEquals("关怀模式下分组也要放大", 19f,
                ((TextView) large.itemView).getTextSize(), 0.5f);
    }
}
