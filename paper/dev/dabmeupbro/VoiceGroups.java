package dev.dabmeupbro;

import de.maxhenkel.voicechat.api.*;
import de.maxhenkel.voicechat.api.events.*;
import java.util.UUID;
import org.bukkit.entity.Player;

final class VoiceGroups implements VoicechatPlugin {
    private volatile VoicechatServerApi server;
    @Override public String getPluginId() { return "dabmeupbro"; }
    @Override public void registerEvents(EventRegistration events) {
        events.registerEvent(VoicechatServerStartedEvent.class, e -> server = e.getVoicechat());
        events.registerEvent(VoicechatServerStoppedEvent.class, e -> server = null);
    }
    UUID group(Player p) {
        var api = server;
        if (api == null || !p.isOnline()) return null;
        var connection = api.getConnectionOf(p.getUniqueId());
        if (connection == null || !connection.isConnected()) return null;
        var group = connection.getGroup();
        return group == null ? null : group.getId();
    }
    boolean same(Player a, Player b) {
        UUID id = group(a);
        return id != null && id.equals(group(b));
    }
}
