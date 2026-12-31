package dev.voicepings;

import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import xaero.common.minimap.waypoints.Waypoint;
import xaero.hud.minimap.BuiltInHudModules;
import xaero.hud.minimap.waypoint.WaypointColor;
import xaero.hud.minimap.waypoint.WaypointVisibilityType;
import xaero.hud.minimap.waypoint.thirdparty.ThirdPartyWaypoints;
import xaero.map.mods.SupportMods;
import static dev.voicepings.Wire.*;

final class XaeroMarks {
    private static final Identifier ORIGIN = Identifier.parse("voicepings:group");
    private static ThirdPartyWaypoints layer;
    private static List<Mark> shown = List.of();

    private static void refresh() {
        if (SupportMods.xaeroMinimap != null) SupportMods.xaeroMinimap.requestWaypointsRefresh();
    }

    static void clear() {
        if (layer == null) return;
        layer.clear();
        layer = null;
        shown = List.of();
        refresh();
    }

    static void show(ClientLevel level, List<Mark> marks) {
        if (marks.isEmpty()) { clear(); return; }
        var session = BuiltInHudModules.MINIMAP.getCurrentSession();
        if (session == null || session.getWorldState().getAutoWorldPath() == null) { clear(); return; }
        var world = session.getWorldManager().getCurrentWorld();
        if (world == null || !level.dimension().equals(world.getDimId())) { clear(); return; }
        var current = world.getContainer().getThirdPartyWaypointManager().get(ORIGIN);
        if (current != layer) { clear(); layer = current; }
        if (shown.equals(marks) && layer.getCount() == marks.size()) return;

        // Reuse bounded slot names: Xaero retains per-slot display overrides across clear().
        boolean rebuild = shown.size() != marks.size() || layer.getCount() != marks.size();
        for (int i = 0; !rebuild && i < marks.size(); i++) rebuild = shown.get(i).id() != marks.get(i).id();
        if (rebuild) layer.clear();
        for (int i = 0; i < marks.size(); i++) {
            Mark mark = marks.get(i);
            Point p = mark.point();
            String slot = Integer.toString(i);
            Waypoint wp = layer.get(slot);
            int y = p.y() == UNKNOWN_Y ? 64 : p.y();
            if (wp == null) {
                boolean mob = !mark.mob().isEmpty();
                String label = mob ? Component.translatable("entity.minecraft." + mark.mob()).getString() + " · " + mark.author() : mark.author();
                wp = new Waypoint(p.x(), y, p.z(), label, mob ? "!" : "+", mob ? WaypointColor.RED : WaypointColor.AQUA);
                wp.setTemporary(true);
                wp.setVisibility(WaypointVisibilityType.GLOBAL);
                wp.setYIncluded(p.y() != UNKNOWN_Y);
                layer.add(slot, wp);
            } else {
                wp.setX(p.x()); wp.setY(y); wp.setZ(p.z());
            }
        }
        shown = marks;
        refresh();
    }
}
