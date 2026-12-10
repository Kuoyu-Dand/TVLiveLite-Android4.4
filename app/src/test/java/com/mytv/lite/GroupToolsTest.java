package com.mytv.lite;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.mytv.lite.data.ChannelGroup;
import com.mytv.lite.data.ChannelRepository;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 分组的隐藏与自定义排序：
 * 「全部频道」页长按分组名操作，结果同时作用于右键呼出的选台面板。
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 19, application = App.class, qualifiers = "w1280dp-h720dp-mdpi")
public class GroupToolsTest {

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        Prefs.init(context);
        Prefs.putSet(Prefs.K_HIDDEN_GROUPS, new java.util.LinkedHashSet<String>());
        Prefs.setGroupOrder(new ArrayList<String>());
    }

    @Test
    public void hideAndShowShouldPersist() {
        assertFalse(Prefs.isGroupHidden("央视"));
        Prefs.setGroupHidden("央视", true);
        assertTrue(Prefs.isGroupHidden("央视"));
        Prefs.setGroupHidden("央视", false);
        assertFalse("恢复显示后应不再算隐藏", Prefs.isGroupHidden("央视"));
    }

    @Test
    public void emptyGroupNameShouldBeIgnored() {
        Prefs.setGroupHidden("", true);
        Prefs.setGroupHidden(null, true);
        assertTrue(Prefs.hiddenGroups().isEmpty());
    }

    @Test
    public void groupOrderShouldRoundTrip() {
        Prefs.setGroupOrder(Arrays.asList("央视", "卫视", "地方"));
        List<String> order = Prefs.groupOrder();
        assertEquals(3, order.size());
        assertEquals("央视", order.get(0));
        assertEquals("地方", order.get(2));
    }

    private List<ChannelGroup> groups() {
        List<ChannelGroup> list = new ArrayList<ChannelGroup>();
        list.add(new ChannelGroup("央视"));
        list.add(new ChannelGroup("卫视"));
        list.add(new ChannelGroup("地方"));
        return list;
    }

    @Test
    public void orderShouldMoveNamedGroupsToFront() {
        List<ChannelGroup> out = ChannelRepository.applyOrder(groups(),
                Arrays.asList("地方", "央视"));
        assertEquals("地方", out.get(0).name);
        assertEquals("央视", out.get(1).name);
        assertEquals("没排到的分组接在后面", "卫视", out.get(2).name);
    }

    @Test
    public void emptyOrderShouldKeepOriginalOrder() {
        List<ChannelGroup> out = ChannelRepository.applyOrder(groups(), new ArrayList<String>());
        assertEquals("央视", out.get(0).name);
        assertEquals("卫视", out.get(1).name);
        assertEquals("地方", out.get(2).name);
    }

    @Test
    public void unknownNamesInOrderShouldBeSkipped() {
        List<ChannelGroup> out = ChannelRepository.applyOrder(groups(),
                Arrays.asList("已删除的组", "卫视"));
        assertEquals(3, out.size());
        assertEquals("卫视", out.get(0).name);
        assertEquals("央视", out.get(1).name);
    }

    @Test
    public void hiddenGroupsShouldSinkToBottom() {
        List<ChannelGroup> out = ChannelRepository.sinkHidden(groups(), Arrays.asList("卫视"));
        assertEquals("没隐藏的保持原顺序", "央视", out.get(0).name);
        assertEquals("地方", out.get(1).name);
        assertEquals("隐藏的沉到最后", "卫视", out.get(2).name);
    }

    @Test
    public void multipleHiddenGroupsShouldKeepRelativeOrder() {
        List<ChannelGroup> out = ChannelRepository.sinkHidden(groups(),
                Arrays.asList("地方", "央视"));
        assertEquals("卫视", out.get(0).name);
        assertEquals("央视", out.get(1).name);
        assertEquals("地方", out.get(2).name);
    }

    @Test
    public void noHiddenGroupShouldKeepEverythingUntouched() {
        List<ChannelGroup> out = ChannelRepository.sinkHidden(groups(), null);
        assertEquals(3, out.size());
        assertEquals("央视", out.get(0).name);
        assertEquals("地方", out.get(2).name);
    }
}
