package pl.ahprice;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;
import pl.ahprice.mixin.HandledScreenAccessor;

import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AhPriceMod implements ClientModInitializer {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG = FabricLoader.getInstance().getConfigDir().resolve("ahprice.json");
    private static final Pattern PRICE = Pattern.compile("Koszt\\s*\\$?\\s*([\\d.,]+)\\s*([kKmMbB]?)");

    // nazwa itemu (male litery) -> maksymalna cena zakupu
    static Map<String, Double> items = new LinkedHashMap<>();
    private static KeyBinding openKey;

    @Override
    public void onInitializeClient() {
        load();

        openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.ahprice.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, "AH Price"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openKey.wasPressed()) {
                if (client.currentScreen == null) client.setScreen(new AhPriceScreen());
            }
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
            dispatcher.register(ClientCommandManager.literal("ahprice")
                .then(ClientCommandManager.literal("add")
                    .then(ClientCommandManager.argument("nazwa", StringArgumentType.string())
                        .then(ClientCommandManager.argument("cena", DoubleArgumentType.doubleArg(0))
                            .executes(ctx -> {
                                String name = StringArgumentType.getString(ctx, "nazwa").toLowerCase(Locale.ROOT).trim();
                                double price = DoubleArgumentType.getDouble(ctx, "cena");
                                items.put(name, price);
                                save();
                                ctx.getSource().sendFeedback(Text.literal("Dodano: " + name + " <= $" + fmt(price)));
                                return 1;
                            }))))
                .then(ClientCommandManager.literal("remove")
                    .then(ClientCommandManager.argument("nazwa", StringArgumentType.string())
                        .executes(ctx -> {
                            String name = StringArgumentType.getString(ctx, "nazwa").toLowerCase(Locale.ROOT).trim();
                            boolean ok = items.remove(name) != null;
                            save();
                            ctx.getSource().sendFeedback(Text.literal(ok ? "Usunieto: " + name : "Nie ma takiego itemu: " + name));
                            return 1;
                        })))
                .then(ClientCommandManager.literal("list")
                    .executes(ctx -> {
                        if (items.isEmpty()) {
                            ctx.getSource().sendFeedback(Text.literal("Lista jest pusta. Uzyj: /ahprice add \"nazwa\" cena"));
                        } else {
                            items.forEach((k, v) -> ctx.getSource().sendFeedback(Text.literal(k + " <= $" + fmt(v))));
                        }
                        return 1;
                    }))
                .then(ClientCommandManager.literal("clear")
                    .executes(ctx -> {
                        items.clear();
                        save();
                        ctx.getSource().sendFeedback(Text.literal("Wyczyszczono liste."));
                        return 1;
                    }))
            ));

        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof HandledScreen<?> hs) {
                ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> highlight(hs, ctx));
            }
        });
    }

    private static void highlight(HandledScreen<?> screen, DrawContext ctx) {
        if (items.isEmpty()) return;
        String title = screen.getTitle().getString().toLowerCase(Locale.ROOT);
        if (!title.contains("market")) return;

        HandledScreenAccessor acc = (HandledScreenAccessor) screen;
        int ox = acc.ahprice$getX();
        int oy = acc.ahprice$getY();
        var slots = screen.getScreenHandler().slots;
        int containerSlots = slots.size() - 36; // bez ekwipunku gracza

        for (int i = 0; i < containerSlots; i++) {
            Slot slot = slots.get(i);
            ItemStack stack = slot.getStack();
            if (stack.isEmpty() || !isDeal(stack)) continue;
            int x = ox + slot.x;
            int y = oy + slot.y;
            ctx.fill(x, y, x + 16, y + 16, 0x4400FF00);
            int c = 0xFF00FF00;
            ctx.fill(x - 1, y - 1, x + 17, y, c);
            ctx.fill(x - 1, y + 16, x + 17, y + 17, c);
            ctx.fill(x - 1, y, x, y + 16, c);
            ctx.fill(x + 16, y, x + 17, y + 16, c);
        }
    }

    private static boolean isDeal(ItemStack stack) {
        String name = stack.getName().getString().toLowerCase(Locale.ROOT);
        Double max = null;
        for (Map.Entry<String, Double> e : items.entrySet()) {
            if (name.contains(e.getKey())) { max = e.getValue(); break; }
        }
        if (max == null) return false;
        double price = readPrice(stack);
        return price >= 0 && price <= max;
    }

    private static double readPrice(ItemStack stack) {
        LoreComponent lore = stack.get(DataComponentTypes.LORE);
        if (lore == null) return -1;
        for (Text line : lore.lines()) {
            Matcher m = PRICE.matcher(line.getString());
            if (m.find()) return parse(m.group(1), m.group(2));
        }
        return -1;
    }

    static double parseInput(String text) {
        Matcher m = Pattern.compile("^\\s*\\$?([\\d.,]+)\\s*([kKmMbB]?)\\s*$").matcher(text == null ? "" : text);
        return m.matches() ? parse(m.group(1), m.group(2)) : -1;
    }

    private static double parse(String num, String suffix) {
        try {
            double mult = switch (suffix.toLowerCase(Locale.ROOT)) {
                case "k" -> 1_000d;
                case "m" -> 1_000_000d;
                case "b" -> 1_000_000_000d;
                default -> 1d;
            };
            String n = num;
            if (mult > 1) {
                n = n.replace(',', '.');
            } else {
                n = n.replace(",", "");
                if (n.matches("\\d{1,3}(\\.\\d{3})+")) n = n.replace(".", "");
            }
            return Double.parseDouble(n) * mult;
        } catch (Exception ex) {
            return -1;
        }
    }

    static String fmt(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    private static void load() {
        try {
            if (Files.exists(CONFIG)) {
                try (Reader r = Files.newBufferedReader(CONFIG)) {
                    Type t = new TypeToken<LinkedHashMap<String, Double>>() {}.getType();
                    Map<String, Double> m = GSON.fromJson(r, t);
                    if (m != null) items = m;
                }
            }
        } catch (Exception ignored) {}
    }

    static void save() {
        try (Writer w = Files.newBufferedWriter(CONFIG)) {
            GSON.toJson(items, w);
        } catch (Exception ignored) {}
    }
                     }
