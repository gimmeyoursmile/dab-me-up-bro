package dev.dabmeupbro;

import java.math.BigDecimal;
import java.util.Locale;

/** Shared schema for config.yml, command input, menu controls and runtime limits. */
enum Setting {
    BOOST(Tab.BOOST,"features.boost","Стойка для подсадки"),
    HEIGHT(Tab.BOOST,"boost.height","Высота, блоки",3.0,1,32,.5),
    FORWARD(Tab.BOOST,"boost.horizontal","Импульс вперёд",.34,0,1.5,.05),
    RADIUS(Tab.BOOST,"boost.radius","Радиус буста",1.0,.5,3,.1),
    REPEAT(Tab.BOOST,"boost.repeat","Серия при удержании"),
    CATCH(Tab.BOOST,"boost.catch","Ловить падающих"),
    CATCH_RADIUS(Tab.BOOST,"boost.catch-radius","Радиус ловли",1.0,.5,3,.1),
    RECOIL(Tab.BOOST,"boost.recoil","Отдача при ловле",.25,0,.75,.05),

    PULL(Tab.CHAIN,"features.pull","Зацеп с уступа"),
    CHAINS(Tab.CHAIN,"pull.chains","Цепочки"),
    LINKS(Tab.CHAIN,"pull.max-hanging","Лимит висящих",3,1,5,1),
    GRAB(Tab.CHAIN,"pull.air-grab","Зацеп в полёте"),
    LIFT_QTE(Tab.CHAIN,"pull.qte","Подъём на CPS"),
    WEIGHT(Tab.CHAIN,"pull.weight","Вес брони и вещей"),
    HUNGER(Tab.CHAIN,"pull.hunger","Расход еды"),
    HANG_COST(Tab.CHAIN,"pull.hang-exhaustion","Истощение в висе / с",.12,0,4,.02),
    LIFT_COST(Tab.CHAIN,"pull.lift-exhaustion","Истощение при подъёме / с",.6,0,4,.05),

    DAB(Tab.DAB,"features.dab","Дай пять"),
    DAB_QTE(Tab.DAB,"dab.qte","Совместный ритм"),
    DAMAGE(Tab.DAB,"dab.damage","Урон от перегруза"),
    JOKES(Tab.DAB,"dab.death-messages","Сообщения о смерти"),
    REGEN(Tab.DAB,"dab.regeneration","Регенерация"),
    STREAK(Tab.DAB,"dab.streak","Серия дэбов"),

    PINGS(Tab.GROUP,"features.pings","Метки группы"),
    MAP(Tab.GROUP,"features.map","Метки с карты"),
    TIME(Tab.GROUP,"lifetime-seconds","Срок метки, с",15,1,300,1),
    RANGE(Tab.GROUP,"aim-distance","Дальность, блоки",96,8,256,8),
    COOLDOWN(Tab.GROUP,"cooldown-ms","Задержка, мс",600,150,10000,50),
    COUNT(Tab.GROUP,"max-per-player","Меток на игрока",3,1,10,1),
    FALLBACK(Tab.GROUP,"actionbar-fallback","Координаты над хотбаром"),
    DOWNED(Tab.GROUP,"features.downed","Нок и спасение"),
    SOS(Tab.GROUP,"features.sos","Сигналы SOS"),
    LEGACY(Tab.GROUP,"compatibility.legacy-sos","SOS для старых клиентов"),

    RIGHT_CLICK(Tab.INPUT,"features.right-click","Жест по ПКМ"),
    SHOULDERS(Tab.INPUT,"features.shoulders","Посадка на плечи"),
    SWAP(Tab.INPUT,"compatibility.swap-qte","Смена рук для QTE"),
    QUICK(Tab.INPUT,"compatibility.quick-key","Быстрый жест /hand quick"),

    ANIM(Tab.EFFECTS,"features.animations","Анимации"),
    HUD(Tab.EFFECTS,"features.hud","Компактный HUD"),
    COMPASS(Tab.EFFECTS,"compatibility.compass","Компас меток"),
    GLOW(Tab.EFFECTS,"features.glow","Подсветка игроков"),
    PARTICLES(Tab.EFFECTS,"features.particles","Частицы"),
    SOUNDS(Tab.EFFECTS,"features.sounds","Звуки"),

    ENABLED(Tab.SERVER,"enabled","Игровые функции"),
    UPDATES(Tab.SERVER,"updates.enabled","Обновлять Fabric"),
    GITHUB(Tab.SERVER,"updates.github","Проверять GitHub"),
    CACHE(Tab.SERVER,"updates.cache-minutes","Кэш релизов, мин",5,1,1440,1);

    enum Tab { BOOST, CHAIN, DAB, GROUP, INPUT, EFFECTS, SERVER }
    final Tab tab;
    final String key,label;
    final Object initial;
    final double min,max,step;

    Setting(Tab tab,String key,String label) { this(tab,key,label,true,0,1,0); }
    Setting(Tab tab,String key,String label,Object initial,double min,double max,double step) {
        this.tab=tab; this.key=key; this.label=label; this.initial=initial;
        this.min=min; this.max=max; this.step=step;
    }
    boolean toggle() { return initial instanceof Boolean; }
    static Setting find(String key) {
        for (var option:values()) if (option.key.equalsIgnoreCase(key)) return option;
        return null;
    }
    Object parse(String input) {
        String s=input.toLowerCase(Locale.ROOT).replace(',','.');
        if (s.equals("reset")) return initial;
        if (toggle()) return switch(s) {
            case "true","on","1" -> true;
            case "false","off","0" -> false;
            default -> throw new IllegalArgumentException("Нужно on или off");
        };
        double v;
        try { v=Double.parseDouble(s); }
        catch (NumberFormatException bad) { throw new IllegalArgumentException("Нужно число"); }
        if (!Double.isFinite(v) || v<min || v>max) throw new IllegalArgumentException("Диапазон: "+number(min)+"–"+number(max));
        if (initial instanceof Integer) {
            if (v!=Math.rint(v)) throw new IllegalArgumentException("Нужно целое число");
            return (int)v;
        }
        return v;
    }
    Object fromConfig(Object raw) {
        if (raw instanceof Boolean && toggle()) return raw;
        if (raw instanceof Number n && !toggle() && Double.isFinite(n.doubleValue())) {
            double v=Math.clamp(n.doubleValue(),min,max);
            if (initial instanceof Integer) return (int)v;
            return v;
        }
        return initial;
    }
    Object adjust(Object value,int steps) {
        if (toggle()) return !(boolean)value;
        var next=BigDecimal.valueOf(((Number)value).doubleValue()).add(BigDecimal.valueOf(step).multiply(BigDecimal.valueOf(steps)));
        return fromConfig(next);
    }
    static String number(double d) { return BigDecimal.valueOf(d).stripTrailingZeros().toPlainString(); }
    static String display(Object v) { return v instanceof Boolean b ? b ? "Вкл" : "Выкл" : number(((Number)v).doubleValue()); }
}
