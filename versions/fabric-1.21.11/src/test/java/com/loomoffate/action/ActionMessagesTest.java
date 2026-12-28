package com.loomoffate.action;

import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

@Isolated // Language.inject 切换 Minecraft 的全局语言。
class ActionMessagesTest {
    private static final Pattern PLACEHOLDER = Pattern.compile("%s");

    @ParameterizedTest
    @ValueSource(strings = {"zh_cn", "en_us", "fr_fr", "ru_ru"})
    void notificationsHaveOnePrefixAndSidebarHasNone(String locale) throws IOException {
        var translations = load(locale);
        var english = load("en_us");
        assertEquals(english.keySet(), translations.keySet());
        String prefix = locale.equals("zh_cn") ? "[命运的织机] " : "[LoomOfFate] ";
        Language previous = Language.getInstance();
        try {
            Language.inject(new Language() {
                public String getOrDefault(String key, String fallback) { return translations.getOrDefault(key, fallback); }
                public boolean has(String key) { return translations.containsKey(key); }
                public boolean isDefaultRightToLeft() { return false; }
                public FormattedCharSequence getVisualOrder(FormattedText text) { return previous.getVisualOrder(text); }
            });
            for (var entry : translations.entrySet()) {
                String key = entry.getKey();
                String raw = entry.getValue();
                long count = PLACEHOLDER.matcher(raw).results().count();
                assertEquals(PLACEHOLDER.matcher(english.get(key)).results().count(), count, key);
                boolean shared = key.startsWith("loomoffate.status.detail.") || key.startsWith("loomoffate.action.abort.");
                if (!shared && !key.startsWith("loomoffate.hud.") && !key.startsWith("loomoffate.cmd.junk.")) {
                    continue;
                }
                Object[] args = IntStream.rangeClosed(1, (int) count).boxed().toArray();
                String translated = Component.translatable(key, args).getString();
                String sent = ActionMessages.notification(key, args).getString();
                assertEquals(shared ? prefix + translated : translated, sent, key);
                String plain = ChatFormatting.stripFormatting(sent);
                assertTrue(plain.startsWith(prefix), key);
                assertEquals(0, plain.lastIndexOf(prefix), key);
                if (!key.startsWith("loomoffate.cmd.junk.")) {
                    var snapshot = new ActionStatusSnapshot(ActionPhase.IDLE, 0, 0, key, args);
                    assertEquals(plain.substring(prefix.length()), ActionMessages.sidebarText(snapshot), key);
                }
            }
        } finally {
            Language.inject(previous);
        }
    }

    private static Map<String, String> load(String locale) throws IOException {
        String resource = "/assets/loomoffate/lang/" + locale + ".json";
        try (var stream = ActionMessagesTest.class.getResourceAsStream(resource)) {
            assertNotNull(stream, resource);
            var json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(stream.readAllBytes())).toString();
            assertFalse(json.startsWith("\uFEFF"), resource);
            Map<String, String> result = new HashMap<>();
            JsonParser.parseString(json).getAsJsonObject().entrySet().forEach(e -> result.put(e.getKey(), e.getValue().getAsString()));
            return result;
        }
    }
}
