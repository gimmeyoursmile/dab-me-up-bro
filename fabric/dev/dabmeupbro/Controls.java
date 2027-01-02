package dev.dabmeupbro;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.input.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import java.nio.file.*;
import java.util.*;
import java.io.IOException;
import java.util.function.Predicate;

public final class Controls {
    private static KeyMapping use, tap, cancel, settings;
    private static boolean tracking,mouseButton;
    private static int heldCode,heldTicks;
    private static final Properties options=new Properties();
    private static final Path file=FabricLoader.getInstance().getConfigDir().resolve("dabmeupbro.properties");
    static boolean on(String name) { return Boolean.parseBoolean(options.getProperty(name,"true")); }
    static String button(KeyMapping binding) { return binding.getTranslatedKeyMessage().getString(); }
    static String tapKey() { return button(tap); }
    static String useKey() { return button(use); }
    static String cancelKey() { return button(cancel); }
    static void init() {
        try {
            Upgrade.copyConfig(file.resolveSibling("voicepings.properties"),file);
            if (Files.exists(file)) try (var in=Files.newInputStream(file)) { options.load(in); }
        } catch (IOException | IllegalArgumentException ex) { System.err.println("Dab Me Up Bro: "+ex); }
        var category=KeyMapping.Category.register(Identifier.parse("dabmeupbro:coop"));
        use=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.dabmeupbro.use",InputConstants.Type.MOUSE,InputConstants.MOUSE_BUTTON_MIDDLE,category));
        tap=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.dabmeupbro.tap",InputConstants.Type.KEYBOARD,InputConstants.KEY_SPACE,category));
        cancel=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.dabmeupbro.cancel",InputConstants.Type.KEYBOARD,InputConstants.KEY_X,category));
        settings=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.dabmeupbro.settings",InputConstants.Type.KEYBOARD,InputConstants.KEY_O,category));
    }
    public static boolean keyboard(long window, KeyEvent key) { return press(window,k->k.matches(key),key.hasAltDown(),false,key.key()); }
    public static boolean mouse(long window,MouseButtonInfo key) {
        var event=new MouseButtonEvent(0,0,key);
        return press(window,k->k.matchesMouse(event),key.hasAltDown(),true,key.button());
    }
    private static boolean press(long window,Predicate<KeyMapping> matches,boolean alt,boolean mouse,int code) {
        if (use==null || alt) return false;
        var mc=Minecraft.getInstance();
        if (mc.player==null || mc.level==null || mc.getWindow().handle()!=window || !mc.isWindowActive() || mc.gui.overlay()!=null) return false;
        if (mc.gui.screen()==null && matches.test(settings)) {
            mc.gui.setScreen(new Preferences()); return true;
        }
        if (!on("enabled") || mc.getConnection()==null) return false;
        if (mc.gui.screen()==null) {
            int id=mc.player.getId();
            if (matches.test(cancel) && (TrialHud.active() || ParkourClient.canCancel(id)
                    || CoopClient.action(id)==CoopWire.Kind.REACH)) {
                tracking=false;
                PingClient.intent(TrialWire.CANCEL); return true;
            }
            // Walking, sprinting and the jump off a shoulder are ordinary Minecraft inputs.
            if (TrialHud.active() && matches.test(tap)) { PingClient.intent(TrialWire.TAP); return true; }
        }
        if (!matches.test(use)) return false;
        boolean stance=mc.gui.screen()==null && mc.player.isShiftKeyDown() && on("gestures")
                && TrialHud.connected() && TrialHud.allowed(TrialWire.HOLD_INPUT);
        if (!PingClient.click(window,stance)) return false;
        if (stance) { tracking=true; mouseButton=mouse; heldCode=code; heldTicks=0; }
        return true;
    }
    public static void release(boolean mouse,int code) {
        if (!tracking || mouseButton!=mouse || heldCode!=code) return;
        tracking=false;
        if (Minecraft.getInstance().getConnection()!=null && TrialHud.connected()) PingClient.intent(TrialWire.RELEASE);
    }
    static void disconnect() { tracking=false; }
    static void tick(Minecraft mc) {
        if (!tracking) return;
        if (mc.player==null || mc.player.isDeadOrDying() || !mc.player.isShiftKeyDown() || !mc.isWindowActive()
                || mc.gui.screen()!=null || mc.gui.overlay()!=null || !mc.mouseHandler.isMouseGrabbed()
                || !on("enabled") || !on("gestures") || !TrialHud.connected() || !TrialHud.allowed(TrialWire.HOLD_INPUT)
                || heldTicks>20 && !ParkourClient.ready(mc.player.getId())) {
            release(mouseButton,heldCode);
            return;
        }
        // The press already arms a single use. Only sustained input renews a series.
        if (++heldTicks%4==0) PingClient.intent(TrialWire.HOLD);
    }

    private static final class Preferences extends Screen {
        private static final String[] names={"enabled","hud","gestures","pings","map","waypoints","animations","auto-camera","sounds","particles","hints","auto-update"};
        private static final String[] titles={"Мод","HUD","Жест по кнопке","Пинг по кнопке","Клик по карте","Метки Xaero","Анимации","Автокамера","Звуки","Частицы","Подсказки","Автообновление"};
        Preferences() { super(Component.literal("Dab Me Up Bro • Кооператив")); }
        private Component label(int i) {
            if (names[i].equals("hud")) return Component.literal(on("hud") ? "HUD: §bКомпактный" : "HUD: §eХотбар");
            return Component.literal(titles[i]+(on(names[i])?": §aВкл":": §cВыкл"));
        }
        @Override protected void init() {
            int y=height/2-68;
            for (int i=0;i<names.length;i++) {
                final int ix=i;
                addRenderableWidget(Button.builder(label(i),b->{
                    options.setProperty(names[ix],Boolean.toString(!on(names[ix])));
                    b.setMessage(label(ix));
                    try (var out=Files.newOutputStream(file)) { options.store(out,"Dab Me Up Bro"); }
                    catch (IOException ex) { System.err.println("Dab Me Up Bro: "+ex); }
                }).bounds(width/2-148+i%2*150,y+i/2*23,146,20).build());
            }
            addRenderableWidget(Button.builder(Component.literal("Назначить кнопки"),b->minecraft.gui.setScreen(new KeyBindsScreen(this,minecraft.options)))
                    .bounds(width/2-148,y+143,146,20).build());
            addRenderableWidget(Button.builder(Component.literal("Готово"),b->onClose()).bounds(width/2+2,y+143,146,20).build());
        }
        @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float delta) {
            super.extractRenderState(g,x,y,delta);
            g.centeredText(font,getTitle(),width/2,height/2-98,0xff69dafb);
            g.centeredText(font,"Жест: "+useKey()+"    QTE: "+tapKey()+"    Отмена: "+cancelKey(),width/2,height/2-84,0xffdddddd);
            g.centeredText(font,ClientUpdater.label(),width/2,height/2+100,0xff86d9ee);
        }
    }
}
