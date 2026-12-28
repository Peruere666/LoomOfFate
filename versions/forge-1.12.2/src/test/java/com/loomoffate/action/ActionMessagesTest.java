package com.loomoffate.action;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.IntStream;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.util.text.translation.LanguageMap;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

@Isolated
class ActionMessagesTest {
    @ParameterizedTest
    @ValueSource(strings = {"zh_cn", "en_us", "fr_fr", "ru_ru"})
    void prefixIsLimitedToNotifications(String locale) throws Exception {
        String resource = "/assets/loomoffate/lang/" + locale + ".lang";
        Map<String, String> translations = new HashMap<>();
        try (InputStream stream = getClass().getResourceAsStream(resource)) {
            assertNotNull(stream, resource);
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            for (String line; (line = reader.readLine()) != null;) {
                int split = line.indexOf('=');
                assertTrue(split > 0, line);
                assertNull(translations.put(line.substring(0, split), line.substring(split + 1)));
            }
        }
        String prefix = locale.equals("zh_cn") ? "[命运的织机] " : "[LoomOfFate] ";
        Map<String, String> previous = currentLanguage();
        try {
            LanguageMap.replaceWith(translations);
            for (Map.Entry<String, String> entry : translations.entrySet()) {
                String key = entry.getKey();
                boolean shared = key.startsWith("loomoffate.status.detail.") || key.startsWith("loomoffate.action.abort.");
                if (!shared && !key.startsWith("loomoffate.hud.") && !key.startsWith("loomoffate.cmd.junk.")) {
                    continue;
                }
                String raw = entry.getValue();
                Object[] args = IntStream.range(1, raw.split("%s", -1).length).boxed().toArray();
                String text = String.format(raw, args);
                String sent = ActionMessages.notification(key, args).getUnformattedText();
                assertEquals(shared ? prefix + text : text, sent, key);
                String plain = TextFormatting.getTextWithoutFormattingCodes(sent);
                assertTrue(plain.startsWith(prefix), key);
                assertEquals(0, plain.lastIndexOf(prefix), key);
                if (!key.startsWith("loomoffate.cmd.junk.")) {
                    ActionStatusSnapshot snapshot = new ActionStatusSnapshot(ActionPhase.IDLE, 0, 0, key, args);
                    assertEquals(plain.substring(prefix.length()), ActionMessages.sidebarText(snapshot), key);
                }
            }
        } finally {
            LanguageMap.replaceWith(previous);
        }
    }

    // 1.12.2 exposes replaceWith but no snapshot API. Restore the test JVM's prior translations.
    @SuppressWarnings("unchecked")
    private static Map<String, String> currentLanguage() throws ReflectiveOperationException {
        Field instance = LanguageMap.class.getDeclaredField("instance");
        Field entries = LanguageMap.class.getDeclaredField("languageList");
        instance.setAccessible(true);
        entries.setAccessible(true);
        return new HashMap<>((Map<String, String>) entries.get(instance.get(null)));
    }
}
