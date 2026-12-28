package dev.wavesandstuff.devtest;

import com.mojang.blaze3d.platform.InputConstants;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.wavesandstuff.Config;
import dev.wavesandstuff.SettingsScreen;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;

/** Works the settings menu with real key presses, wheel turns and clicks: -Dwaves.test.settings=true */
final class SettingsTest {
	private final ClientGameTestContext context;
	private int failed;

	private SettingsTest(ClientGameTestContext context) {
		this.context = context;
	}

	static void run(ClientGameTestContext context) {
		SettingsTest test = new SettingsTest(context);
		try (var world = context.worldBuilder().create()) {
			context.waitTicks(20);
			test.menu();
			test.sizes();
			if (FabricLoader.getInstance().isModLoaded("modmenu")) {
				test.modMenu();
			} else {
				System.out.println("SETTINGS without Mod Menu");
			}
		}
		System.out.println("SETTINGS_DONE failed=" + test.failed);
		if (test.failed > 0) {
			throw new AssertionError(test.failed + " settings checks failed");
		}
	}

	private void check(String what, boolean ok, Object seen) {
		System.out.println("SETTINGS " + (ok ? "ok   " : "FAIL ") + what + " (" + seen + ")");
		failed += ok ? 0 : 1;
	}

	private void menu() {
		var input = context.getInput();
		input.pressKey(InputConstants.KEY_H);
		context.waitTicks(3);
		check("H opens the menu", open(), open());
		context.takeScreenshot("settings_top");
		check("has something to scroll", max() > 0, max());

		input.setCursorPos(px(list(l -> (double) l.getX() + l.getWidth() / 2)), py(list(l -> (double) l.getY() + l.getHeight() / 2)));
		input.scroll(-3);
		context.waitTicks(2);
		double wheel = scrolled();
		check("wheel scrolls down", wheel > 0, wheel);
		input.scroll(-60);
		context.waitTicks(2);
		check("wheel stops at the end", scrolled() == max(), scrolled() + " of " + max());
		context.takeScreenshot("settings_bottom");

		click(control(8));
		check("Quiet Shore turns off", !Config.get().quietShore, Config.get().quietShore);

		// The bar sits just right of the rows: at the end of the list, so its handle is at the bottom.
		double barX = list(l -> l.getRowRight() + 11.0);
		double bottom = list(l -> l.getBottom() - 8.0);
		double top = list(l -> l.getY() + 4.0);
		drag(barX, bottom, barX, top - 40);
		check("dragging the bar goes back up", scrolled() == 0, scrolled());
		drag(barX, top + 4, barX, bottom + 60);
		check("dragging the bar goes down", scrolled() == max(), scrolled());
		drag(barX, bottom, barX, top - 40);

		AbstractWidget height = control(1);
		drag(height.getX() + 40, height.getY() + 10, height.getX() + height.getWidth() + 30, height.getY() + 10);
		check("slider to the right end", Config.get().waveHeight == 2.0F, Config.get().waveHeight);
		drag(height.getX() + height.getWidth() - 6, height.getY() + 10, height.getX() - 30, height.getY() + 10);
		check("slider to the left end", Config.get().waveHeight == 0.0F, Config.get().waveHeight);
		drag(height.getX() + 4, height.getY() + 10, height.getX() + 60, height.getY() + 10);
		float dragged = Config.get().waveHeight;
		check("slider in the middle", dragged > 0.8F && dragged < 1.3F, dragged);
		input.pressKey(InputConstants.KEY_RIGHT);
		context.waitTicks(2);
		check("arrow key is one step", Math.abs(Config.get().waveHeight - dragged - 0.05F) < 0.001F, Config.get().waveHeight);
		context.waitTicks(20);
		check("saved while still open", file().contains("\"waveHeight\": " + Config.get().waveHeight) && file().contains("\"quietShore\": false"), file().replaceAll("\\s+", " "));

		click(control(0));
		check("Waves turns off", !Config.get().enabled, Config.get().enabled);
		check("the rest greys out", !control(1).active && control(0).active, control(1).active);
		context.takeScreenshot("settings_off");
		float before = Config.get().waveHeight;
		click(control(1));
		check("greyed out slider stays put", Config.get().waveHeight == before, Config.get().waveHeight);
		click(control(0));
		check("Waves turns on again", Config.get().enabled && control(1).active, Config.get().enabled);

		input.pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(3);
		check("Esc closes back to the game", context.computeOnClient(c -> c.gui.screen() == null), "");
		input.pressKey(InputConstants.KEY_H);
		context.waitTicks(3);
		check("reopened with the same values", control(1).getMessage().getString().startsWith(trim(before)), control(1).getMessage().getString());
		context.clickScreenButton("waves-and-stuff.settings.reset");
		context.waitTicks(2);
		check("reset", Config.get().waveHeight == 0.8F && Config.get().quietShore, Config.get().waveHeight);
		check("reset shows on the slider", control(1).getMessage().getString().startsWith("0.8 "), control(1).getMessage().getString());
		context.clickScreenButton("gui.done");
		context.waitTicks(3);
		check("Done closes and saves", context.computeOnClient(c -> c.gui.screen() == null) && file().contains("\"waveHeight\": 0.8,") && file().contains("\"quietShore\": true"), "");

		// Tab and arrows only.
		input.pressKey(InputConstants.KEY_H);
		context.waitTicks(3);
		for (int i = 0; i < 9; i++) {
			input.pressKey(InputConstants.KEY_TAB);
			context.waitTicks(1);
		}
		check("Tab scrolls to the last setting", scrolled() > 0, scrolled());
		input.pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(3);

		// Typing an h in chat must not open it.
		input.pressKey(options -> options.keyChat);
		context.waitTicks(3);
		input.pressKey(InputConstants.KEY_H);
		context.waitTicks(3);
		check("H in chat does not open it", !open(), "");
		input.pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(3);
	}

	/** GUI scales only: resizing the window can lose the graphics device with some drivers, with or without this mod. */
	private void sizes() {
		for (int scale : new int[] {1, 2, 3, 0}) {
			context.runOnClient(c -> {
				c.options.guiScale().set(scale);
				c.resizeGui();
			});
			context.setScreen(() -> new SettingsScreen(null));
			context.waitTicks(3);
			check("scale " + scale + " bar is on screen", list(l -> l.getRowRight() + 14.0) <= list(l -> (double) l.getWidth()), "scrolls " + max());
			context.takeScreenshot("scale_" + scale);
		}
		context.runOnClient(c -> c.gui.setScreen(null));
	}

	private void modMenu() {
		context.setScreen(() -> ModMenuApi.createModsScreen(null));
		context.waitTicks(30);
		context.getInput().typeChars("Waves");
		context.waitTicks(10);
		context.takeScreenshot("modmenu");
		// Click our entry in the list, then Mod Menu's own settings button.
		double[] entry = context.computeOnClient(c -> {
			for (GuiEventListener child : c.gui.screen().children()) {
				if (child instanceof AbstractSelectionList<?> mods) {
					for (GuiEventListener row : mods.children()) {
						if (row instanceof com.terraformersmc.modmenu.gui.widget.entries.ModListEntry mod && mod.getMod().getId().equals("waves-and-stuff")) {
							return new double[] {mod.getX() + 60, mod.getY() + mod.getHeight() / 2.0};
						}
					}
				}
			}
			return null;
		});
		check("listed in Mod Menu", entry != null, "");
		context.getInput().setCursorPos(px(entry[0]), py(entry[1]));
		context.waitTicks(1);
		context.getInput().pressMouse(1);
		context.waitTicks(10);
		context.takeScreenshot("modmenu_picked");
		AbstractWidget configure = context.computeOnClient(c -> {
			for (GuiEventListener child : c.gui.screen().children()) {
				if (child instanceof AbstractWidget w && w.getMessage().getString().contains("Configure")) {
					return w;
				}
			}
			return null;
		});
		check("settings button is there and lit", configure != null && configure.active, configure == null ? "none" : configure.getMessage().getString());
		var mods = context.computeOnClient(c -> c.gui.screen());
		click(configure);
		context.waitTicks(3);
		check("Mod Menu's button opens the settings", open(), context.computeOnClient(c -> String.valueOf(c.gui.screen())));
		context.takeScreenshot("modmenu_settings");
		context.getInput().setCursorPos(px(control(1).getX()), py(control(1).getY()));
		context.getInput().scroll(-60);
		context.waitTicks(2);
		click(control(7));
		check("a change made from Mod Menu counts", !Config.get().footsteps, Config.get().footsteps);
		context.clickScreenButton("gui.done");
		context.waitTicks(3);
		check("Done goes back to Mod Menu", context.computeOnClient(c -> c.gui.screen()) == mods, "");
		check("and it is saved", file().contains("\"footsteps\": false"), "");
		context.runOnClient(c -> c.gui.setScreen(null));
	}

	private boolean open() {
		return context.computeOnClient(c -> c.gui.screen() instanceof SettingsScreen);
	}

	private String file() {
		try {
			return Files.readString(FabricLoader.getInstance().getConfigDir().resolve("waves-and-stuff.json"));
		} catch (java.io.IOException e) {
			return e.toString();
		}
	}

	private static String trim(float value) {
		return value == (int) value ? Integer.toString((int) value) : Float.toString(value);
	}

	private static AbstractSelectionList<?> rows(Minecraft client) {
		return (AbstractSelectionList<?>) client.gui.screen().children().stream().filter(AbstractSelectionList.class::isInstance).findFirst().orElseThrow();
	}

	private double list(java.util.function.Function<AbstractSelectionList<?>, Double> get) {
		return context.computeOnClient(c -> get.apply(rows(c)));
	}

	private double scrolled() {
		return list(AbstractScrollArea::scrollAmount);
	}

	private double max() {
		return list(l -> (double) l.maxScrollAmount());
	}

	/** The nth setting's button or slider, counted from the top. */
	private AbstractWidget control(int n) {
		return context.computeOnClient(c -> {
			List<AbstractWidget> found = new ArrayList<>();
			for (GuiEventListener row : rows(c).children()) {
				((ContainerEventHandler) row).children().forEach(w -> found.add((AbstractWidget) w));
			}
			return found.get(n);
		});
	}

	private double px(double guiX) {
		return context.computeOnClient(c -> guiX * c.getWindow().getScreenWidth() / c.getWindow().getGuiScaledWidth());
	}

	private double py(double guiY) {
		return context.computeOnClient(c -> guiY * c.getWindow().getScreenHeight() / c.getWindow().getGuiScaledHeight());
	}

	private void click(AbstractWidget widget) {
		context.getInput().setCursorPos(px(widget.getX() + widget.getWidth() / 2.0), py(widget.getY() + widget.getHeight() / 2.0));
		context.waitTicks(1);
		context.getInput().pressMouse(1);
		context.waitTicks(2);
	}

	private void drag(double x0, double y0, double x1, double y1) {
		context.getInput().setCursorPos(px(x0), py(y0));
		context.waitTicks(1);
		context.getInput().holdMouse(1);
		context.waitTicks(1);
		for (int i = 1; i <= 8; i++) {
			context.getInput().setCursorPos(px(x0 + (x1 - x0) * i / 8), py(y0 + (y1 - y0) * i / 8));
			context.waitTicks(1);
		}
		context.getInput().releaseMouse(1);
		context.waitTicks(2);
	}
}
