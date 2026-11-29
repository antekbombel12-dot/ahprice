package pl.ahprice;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class AhPriceScreen extends Screen {
    private static final int PER_PAGE = 5;

    private TextFieldWidget nameField;
    private TextFieldWidget priceField;
    private String savedName = "";
    private String savedPrice = "";
    private String message = "";
    private int page = 0;
    private final List<Map.Entry<String, Double>> shown = new ArrayList<>();

    public AhPriceScreen() {
        super(Text.literal("AH Price"));
    }

    @Override
    protected void init() {
        int cx = this.width / 2;

        nameField = new TextFieldWidget(textRenderer, cx - 100, 28, 200, 20, Text.literal("Nazwa"));
        nameField.setMaxLength(64);
        nameField.setPlaceholder(Text.literal("Nazwa itemu"));
        nameField.setText(savedName);
        addDrawableChild(nameField);

        priceField = new TextFieldWidget(textRenderer, cx - 100, 52, 200, 20, Text.literal("Cena"));
        priceField.setMaxLength(24);
        priceField.setPlaceholder(Text.literal("Maks. cena (np. 800 lub 1.5k)"));
        priceField.setText(savedPrice);
        addDrawableChild(priceField);

        addDrawableChild(ButtonWidget.builder(Text.literal("Dodaj / zmień"), b -> add())
            .dimensions(cx - 100, 76, 200, 20).build());

        shown.clear();
        shown.addAll(AhPriceMod.items.entrySet());
        int pages = Math.max(1, (shown.size() + PER_PAGE - 1) / PER_PAGE);
        if (page >= pages) page = pages - 1;

        int start = page * PER_PAGE;
        for (int i = 0; i < PER_PAGE && start + i < shown.size(); i++) {
            String key = shown.get(start + i).getKey();
            addDrawableChild(ButtonWidget.builder(Text.literal("Usuń"), b -> remove(key))
                .dimensions(cx + 50, 118 + i * 22, 50, 18).build());
        }

        addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> { page--; rebuild(); })
            .dimensions(cx - 100, 118 + PER_PAGE * 22 + 4, 40, 20).build()).active = page > 0;
        addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> { page++; rebuild(); })
            .dimensions(cx + 60, 118 + PER_PAGE * 22 + 4, 40, 20).build()).active = page < pages - 1;
        addDrawableChild(ButtonWidget.builder(Text.literal("Zamknij"), b -> close())
            .dimensions(cx - 40, 118 + PER_PAGE * 22 + 4, 80, 20).build());
    }

    private void rebuild() {
        savedName = nameField.getText();
        savedPrice = priceField.getText();
        clearAndInit();
    }

    private void add() {
        String name = nameField.getText().toLowerCase(Locale.ROOT).trim();
        double price = AhPriceMod.parseInput(priceField.getText());
        if (name.isEmpty()) { message = "Wpisz nazwę itemu."; rebuildKeep(); return; }
        if (price < 0) { message = "Zła cena. Przykład: 800 albo 1.5k"; rebuildKeep(); return; }
        AhPriceMod.items.put(name, price);
        AhPriceMod.save();
        savedName = "";
        savedPrice = "";
        message = "Dodano: " + name;
        clearAndInit();
    }

    private void rebuildKeep() {
        savedName = nameField.getText();
        savedPrice = priceField.getText();
        clearAndInit();
    }

    private void remove(String key) {
        AhPriceMod.items.remove(key);
        AhPriceMod.save();
        message = "Usunięto: " + key;
        rebuild();
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        int cx = this.width / 2;
        ctx.drawCenteredTextWithShadow(textRenderer, Text.literal("AH Price – kupuj tanio"), cx, 10, 0xFFFFFFFF);
        if (!message.isEmpty()) {
            ctx.drawCenteredTextWithShadow(textRenderer, Text.literal(message), cx, 102, 0xFFFFFF55);
        }
        int start = page * PER_PAGE;
        for (int i = 0; i < PER_PAGE && start + i < shown.size(); i++) {
            Map.Entry<String, Double> e = shown.get(start + i);
            String line = e.getKey() + "  <= $" + AhPriceMod.fmt(e.getValue());
            ctx.drawTextWithShadow(textRenderer, Text.literal(line), cx - 100, 123 + i * 22, 0xFF55FF55);
        }
        if (shown.isEmpty()) {
            ctx.drawCenteredTextWithShadow(textRenderer, Text.literal("Lista jest pusta"), cx, 125, 0xFFAAAAAA);
        }
    }
}
