package ink.ziip.hammer.hammercore.feature.nexo.glyph;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.TranslationArgument;

/** Restyles Innova's reserved characters without reparsing legacy colors or changing text. */
final class NexoShiftText {
    private static final Key SHIFT = Key.key("nexo:shift");
    private static final Key MANA = Key.key("nexo:default");
    private static final TextReplacementConfig FONTS = TextReplacementConfig.builder()
            .match("[\uEB20-\uEB33]+|[\uEB66-\uEB68]+")
            .replacement((match, text) -> text.font(match.group().charAt(0) <= '\uEB33' ? SHIFT : MANA))
            .build();

    private NexoShiftText() {}

    static Component style(Component original) {
        if (original == null || !containsTargetGlyph(original)) return original;
        Component result = original.replaceText(FONTS);
        return result.equals(original) ? original : result;
    }

    static int upperContainerSlots(int windowType) {
        // Generic 9x1 through 9x6 containers. Never restyle the player's lower inventory.
        return windowType >= 0 && windowType < 6 ? (windowType + 1) * 9 : 0;
    }

    private static boolean containsTargetGlyph(Component component) {
        if (component instanceof TextComponent text && hasTargetChar(text.content())) {
            return true;
        }
        if (component instanceof TranslatableComponent translatable) {
            String fallback = translatable.fallback();
            if (fallback != null && hasTargetChar(fallback)) return true;
            for (TranslationArgument arg : translatable.arguments()) {
                if (containsTargetGlyph(arg.asComponent())) return true;
            }
        }
        for (Component child : component.children()) {
            if (containsTargetGlyph(child)) return true;
        }
        return false;
    }

    private static boolean hasTargetChar(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= '\uEB20' && c <= '\uEB33') || (c >= '\uEB66' && c <= '\uEB68')) {
                return true;
            }
        }
        return false;
    }
}
