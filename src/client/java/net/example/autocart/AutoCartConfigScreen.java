package net.example.autocart;

import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class AutoCartConfigScreen {
    public static Screen create(Screen parent) {
        ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Component.literal("Zakopt"))
                .setSavingRunnable(AutoCartConfig::save);

        ConfigCategory general = builder.getOrCreateCategory(Component.literal("Основное"));
        ConfigEntryBuilder eb = builder.entryBuilder();

        general.addEntry(eb.startBooleanToggle(Component.literal("Включен"), AutoCartConfig.enabled)
                .setDefaultValue(true)
                .setSaveConsumer(v -> AutoCartConfig.enabled = v)
                .build());

        general.addEntry(eb.startBooleanToggle(Component.literal("Aim"), AutoCartConfig.aim)
                .setDefaultValue(false)
                .setTooltip(Component.literal("Камера поворачивается к месту установки и возвращается обратно"))
                .setSaveConsumer(v -> AutoCartConfig.aim = v)
                .build());

        general.addEntry(eb.startIntSlider(Component.literal("Скорость наведения"), AutoCartConfig.aimSpeed, 1, 20)
                .setDefaultValue(11)
                .setTooltip(Component.literal("20 — почти мгновенно, 1 — очень медленно"))
                .setSaveConsumer(v -> AutoCartConfig.aimSpeed = v)
                .build());

        general.addEntry(eb.startDoubleField(Component.literal("Максимальная дальность (блоки)"), AutoCartConfig.maxReach)
                .setDefaultValue(4.5)
                .setMin(1.0)
                .setMax(10.0)
                .setSaveConsumer(v -> AutoCartConfig.maxReach = v)
                .build());

        general.addEntry(eb.startIntField(Component.literal("Таймаут установки (тики)"), AutoCartConfig.timeoutTicks)
                .setDefaultValue(40)
                .setMin(5)
                .setMax(200)
                .setSaveConsumer(v -> AutoCartConfig.timeoutTicks = v)
                .build());

        return builder.build();
    }
}
