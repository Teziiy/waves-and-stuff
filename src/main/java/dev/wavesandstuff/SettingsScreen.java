package dev.wavesandstuff;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

/** Every setting in one scrolling list. Changes show in the sea at once and are written to the settings file. */
public final class SettingsScreen extends Screen {
	private static final String KEY = "waves-and-stuff.setting.";
	private static final int CONTROL_WIDTH = 112;
	private static final int LINE = 10;
	/** Ticks without a change before the file is written, so dragging a slider does not write it over and over. */
	private static final int SAVE_AFTER = 10;

	private final Screen parent;
	private final Config config = Config.get().copy();
	private HeaderAndFooterLayout layout;
	private Rows rows;
	private Button reset;
	private int unsavedFor = -1;

	public SettingsScreen(Screen parent) {
		super(Component.translatable("waves-and-stuff.settings"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		double scrolled = rows == null ? 0.0 : rows.scrollAmount();
		layout = new HeaderAndFooterLayout(this);
		layout.addTitleHeader(title, font);
		rows = layout.addToContents(new Rows(minecraft, width));
		LinearLayout buttons = layout.addToFooter(LinearLayout.horizontal().spacing(8));
		reset = buttons.addChild(Button.builder(Component.translatable("waves-and-stuff.settings.reset"), button -> resetAll()).width(150).build());
		buttons.addChild(Button.builder(CommonComponents.GUI_DONE, button -> onClose()).width(150).build());
		layout.visitWidgets(this::addRenderableWidget);
		layout.arrangeElements();
		rows.updateSize(width, layout);
		rows.setScrollAmount(scrolled);
		refresh();
	}

	private void resetAll() {
		config.set(new Config());
		rows.children().forEach(Row::showValue);
		changed();
	}

	private void changed() {
		Config.use(config);
		unsavedFor = 0;
		refresh();
	}

	private void refresh() {
		reset.active = !config.same(new Config());
		rows.children().forEach(row -> row.allow(config.enabled));
	}

	@Override
	public void tick() {
		if (unsavedFor >= 0 && ++unsavedFor > SAVE_AFTER) {
			save();
		}
	}

	private void save() {
		if (unsavedFor >= 0) {
			unsavedFor = -1;
			Config.save();
		}
	}

	@Override
	public void removed() {
		save();
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	private final class Rows extends ContainerObjectSelectionList<Row> {
		Rows(Minecraft minecraft, int width) {
			super(minecraft, width, 0, 0, 36);
			heading("waves");
			toggle("enabled", c -> c.enabled, (c, on) -> c.enabled = on);
			slider("waveHeight", 0.0F, 2.0F, 0.05F, "blocks", 1.0F, c -> c.waveHeight, (c, v) -> c.waveHeight = v);
			slider("secondsBetweenWaves", 7.0F, 60.0F, 1.0F, "seconds", 1.0F, c -> c.secondsBetweenWaves, (c, v) -> c.secondsBetweenWaves = v);
			slider("spillDistance", 0.0F, 9.0F, 0.5F, "blocks", 1.0F, c -> c.spillDistance, (c, v) -> c.spillDistance = v);
			slider("radius", 16.0F, 80.0F, 2.0F, "blocks", 1.0F, c -> (float) c.radius, (c, v) -> c.radius = Math.round(v));
			heading("foamAndSplashes");
			slider("foam", 0.0F, 2.0F, 0.1F, "percent", 100.0F, c -> c.foam, (c, v) -> c.foam = v);
			toggle("splashes", c -> c.splashes, (c, on) -> c.splashes = on);
			toggle("footsteps", c -> c.footsteps, (c, on) -> c.footsteps = on);
			heading("sound");
			toggle("quietShore", c -> c.quietShore, (c, on) -> c.quietShore = on);
		}

		private void heading(String name) {
			addEntry(new Heading(Component.translatable("waves-and-stuff.settings." + name)), getItemCount() == 0 ? 18 : 26);
		}

		private void toggle(String name, Function<Config, Boolean> get, BiConsumer<Config, Boolean> set) {
			CycleButton<Boolean> button = CycleButton.onOffBuilder(get.apply(config)).displayOnlyValue()
					.create(0, 0, CONTROL_WIDTH, 20, Component.translatable(KEY + name), (pressed, on) -> {
						set.accept(config, on);
						changed();
					});
			add(name, button, () -> button.setValue(get.apply(config)));
		}

		private void slider(String name, float min, float max, float step, String unit, float shownAs, Function<Config, Float> get, BiConsumer<Config, Float> set) {
			Slider slider = new Slider(Component.translatable(KEY + name), min, max, step, unit, shownAs, get, set);
			add(name, slider, slider::showValue);
		}

		private void add(String name, AbstractWidget control, Runnable showValue) {
			List<FormattedCharSequence> about = font.split(Component.translatable(KEY + name + ".about"), getRowWidth() - CONTROL_WIDTH - 16);
			addEntry(new Setting(name, control, about, showValue), Math.max(28, LINE * (about.size() + 1) + 10));
		}

		@Override
		public int getRowWidth() {
			return Math.min(310, width - 40);
		}

		/** Also drawn, at full length, when the window is tall enough to show every setting. */
		@Override
		protected void extractScrollbar(GuiGraphicsExtractor graphics) {
			if (scrollable()) {
				super.extractScrollbar(graphics);
				return;
			}
			graphics.fill(scrollBarX(), getY(), scrollBarX() + scrollbarWidth(), getBottom(), 0xFF000000);
			graphics.fill(scrollBarX(), getY(), scrollBarX() + scrollbarWidth(), getBottom(), 0xFF808080);
			graphics.fill(scrollBarX(), getY(), scrollBarX() + scrollbarWidth() - 1, getBottom() - 1, 0xFFC0C0C0);
		}
	}

	private abstract static class Row extends ContainerObjectSelectionList.Entry<Row> {
		/** Picks up the value again after it was changed from elsewhere. */
		void showValue() {
		}

		/** Settings do nothing while the waves are off. */
		void allow(boolean wavesOn) {
		}
	}

	private final class Heading extends Row {
		private final Component text;

		Heading(Component text) {
			this.text = text;
		}

		@Override
		public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
			graphics.text(font, text, getContentX(), getContentBottom() - LINE, 0xFF7FE0E8);
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return List.of();
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.of();
		}
	}

	private final class Setting extends Row {
		private final String name;
		private final AbstractWidget control;
		private final List<FormattedCharSequence> about;
		private final Runnable showValue;

		Setting(String name, AbstractWidget control, List<FormattedCharSequence> about, Runnable showValue) {
			this.name = name;
			this.control = control;
			this.about = about;
			this.showValue = showValue;
		}

		@Override
		public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
			Font font = SettingsScreen.this.font;
			int y = getContentYMiddle() - LINE * (about.size() + 1) / 2 + 1;
			graphics.text(font, Component.translatable(KEY + name), getContentX(), y, control.active ? 0xFFFFFFFF : 0xFF808080);
			for (FormattedCharSequence line : about) {
				y += LINE;
				graphics.text(font, line, getContentX(), y, control.active ? 0xFFA8A8A8 : 0xFF686868);
			}
			control.setPosition(getContentRight() - control.getWidth(), getContentYMiddle() - control.getHeight() / 2);
			control.extractRenderState(graphics);
		}

		@Override
		void showValue() {
			showValue.run();
		}

		@Override
		void allow(boolean wavesOn) {
			control.active = wavesOn || name.equals("enabled");
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return List.of(control);
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.of(control);
		}
	}

	private final class Slider extends AbstractSliderButton {
		private final Component name;
		private final float min;
		private final float max;
		private final float step;
		private final String unit;
		private final float shownAs;
		private final Function<Config, Float> get;
		private final BiConsumer<Config, Float> set;

		Slider(Component name, float min, float max, float step, String unit, float shownAs, Function<Config, Float> get, BiConsumer<Config, Float> set) {
			super(0, 0, CONTROL_WIDTH, 20, Component.empty(), 0.0);
			this.name = name;
			this.min = min;
			this.max = max;
			this.step = step;
			this.unit = unit;
			this.shownAs = shownAs;
			this.get = get;
			this.set = set;
			showValue();
		}

		void showValue() {
			value = (get.apply(config) - min) / (max - min);
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.translatable("waves-and-stuff.unit." + unit, Config.plain(get.apply(config) * shownAs)));
		}

		@Override
		protected void applyValue() {
			float before = get.apply(config);
			float picked = Config.round(min + Math.round(value * (max - min) / step) * step);
			value = (picked - min) / (max - min);
			if (picked != before) {
				set.accept(config, picked);
				changed();
			}
		}

		/** One step per press; the game's own sliders move by a pixel, which would snap straight back here. */
		@Override
		public boolean keyPressed(KeyEvent event) {
			if (canChangeValue && (event.isLeft() || event.isRight())) {
				setValue(value + (event.isLeft() ? -step : step) / (max - min));
				return true;
			}
			return super.keyPressed(event);
		}

		@Override
		protected MutableComponent createNarrationMessage() {
			return Component.translatable("gui.narrate.slider", CommonComponents.optionNameValue(name, getMessage()));
		}
	}
}
