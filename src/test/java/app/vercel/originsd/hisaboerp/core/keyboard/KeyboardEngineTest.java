package app.vercel.originsd.hisaboerp.core.keyboard;

import javafx.scene.input.KeyCode;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class KeyboardEngineTest {

    @Test
    void screenScopedBindingOverridesGlobalBinding() {
        ShortcutRegistry registry = new ShortcutRegistry();
        AtomicInteger globalCount = new AtomicInteger();
        AtomicInteger screenCount = new AtomicInteger();

        ShortcutKey altF1 = ShortcutKey.alt(KeyCode.F1);
        registry.registerGlobal(altF1, "Shut Company", globalCount::incrementAndGet);

        assertThat(registry.dispatch(altF1)).isTrue();
        assertThat(globalCount.get()).isEqualTo(1);

        registry.registerScreen(altF1, "Detailed View", screenCount::incrementAndGet);
        assertThat(registry.dispatch(altF1)).isTrue();
        assertThat(screenCount.get()).isEqualTo(1);
        assertThat(globalCount.get()).isEqualTo(1);

        registry.clearScreenBindings();
        assertThat(registry.dispatch(altF1)).isTrue();
        assertThat(globalCount.get()).isEqualTo(2);
    }

    @Test
    void singleKeyHotkeyHandlerDispatchesRegisteredLetters() {
        SingleKeyHotkeyHandler handler = new SingleKeyHotkeyHandler();
        AtomicInteger calls = new AtomicInteger();

        handler.register('a', calls::incrementAndGet);
        assertThat(handler.handle(KeyCode.A)).isTrue();
        assertThat(handler.handle(KeyCode.Z)).isFalse();
        assertThat(calls.get()).isEqualTo(1);
    }
}
