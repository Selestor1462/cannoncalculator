package dev.selestor1462.cannonencoder.client.gui;

import dev.selestor1462.cannonencoder.client.ClientSessionContext;
import dev.selestor1462.cannonencoder.client.HighlightManager;
import dev.selestor1462.cannonencoder.client.easyplace.EasyPlaceManager;
import dev.selestor1462.cannonencoder.state.ClientStateStore;
import dev.selestor1462.cannonencoder.state.SessionState;
import java.util.function.UnaryOperator;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;

final class CannonSettingsScreen extends Screen {
    private final Screen parent;
    private final ClientStateStore stateStore;
    private final HighlightManager highlights;
    private final EasyPlaceManager easyPlace;

    CannonSettingsScreen(Screen parent, ClientStateStore stateStore, HighlightManager highlights, EasyPlaceManager easyPlace) {
        super(Component.translatable("cannoncalculator.gui.settings"));
        this.parent = parent;
        this.stateStore = stateStore;
        this.highlights = highlights;
        this.easyPlace = easyPlace;
    }

    @Override
    protected void init() {
        int x = (this.width - 180) / 2;
        int y = this.height / 2 - 52;
        Button easyPlaceButton = Button.builder(Component.empty(), button -> {
            boolean enabled = this.easyPlace.toggle();
            save(state -> state.withEasyPlace(enabled));
            updateEasyPlaceButton(button);
        }).bounds(x, y, 180, 20).build();
        easyPlaceButton.active = this.easyPlace != null;
        updateEasyPlaceButton(easyPlaceButton);
        this.addRenderableWidget(easyPlaceButton);

        Button railsButton = Button.builder(Component.empty(), button -> {
            boolean enabled = this.highlights.toggleSequentialRails();
            save(state -> state.withSequentialRails(enabled));
            updateRailsButton(button);
        }).bounds(x, y + 24, 180, 20).build();
        updateRailsButton(railsButton);
        this.addRenderableWidget(railsButton);

        Button glowButton = Button.builder(Component.empty(), button -> {
            boolean visible = !this.highlights.isVisible();
            this.highlights.setVisible(visible);
            save(state -> state.withHighlightsVisible(visible));
            updateGlowButton(button);
        }).bounds(x, y + 48, 180, 20).build();
        updateGlowButton(glowButton);
        this.addRenderableWidget(glowButton);

        this.addRenderableWidget(Button.builder(Component.translatable("cannoncalculator.gui.easyplace_keybinds"), button ->
            this.minecraft.gui.setScreen(new KeyBindsScreen(this, this.minecraft.options))
        ).bounds(x, y + 72, 180, 20).build());
        this.addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> this.onClose())
            .bounds(x, y + 104, 180, 20).build());
    }

    private void save(UnaryOperator<SessionState> change) {
        ClientSessionContext.resolve(this.minecraft).ifPresent(context -> {
            String world = context.environmentKey();
            this.stateStore.set(world, change.apply(this.stateStore.get(world)));
        });
    }

    private void updateEasyPlaceButton(Button button) {
        boolean enabled = this.easyPlace != null && this.easyPlace.isEnabled();
        button.setMessage(Component.translatable(enabled ? "cannoncalculator.gui.easyplace_btn_on" : "cannoncalculator.gui.easyplace_btn_off"));
        button.setTooltip(Tooltip.create(Component.translatable(enabled ? "cannoncalculator.gui.easyplace_active" : "cannoncalculator.gui.easyplace_inactive")));
    }

    private void updateRailsButton(Button button) {
        boolean sequential = this.highlights.isSequentialRails();
        button.setMessage(Component.translatable(sequential ? "cannoncalculator.gui.rails_step" : "cannoncalculator.gui.rails_all"));
        button.setTooltip(Tooltip.create(Component.translatable(sequential ? "cannoncalculator.gui.rails_step_tooltip" : "cannoncalculator.gui.rails_all_tooltip")));
    }

    private void updateGlowButton(Button button) {
        button.setMessage(Component.translatable(this.highlights.isVisible() ? "cannoncalculator.gui.glow_on" : "cannoncalculator.gui.glow_off"));
        button.setTooltip(Tooltip.create(Component.translatable("cannoncalculator.gui.glow_tooltip")));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        graphics.centeredText(this.font, this.title, this.width / 2, this.height / 2 - 72, 0xFFFFFFFF);
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(this.parent);
    }
}
