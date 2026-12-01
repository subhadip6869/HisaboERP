package app.vercel.originsd.hisaboerp.core.keyboard;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central registry mapping Tally ERP 9 function keys and modifier shortcuts to actions.
 * Supports global bindings and screen-scoped overrides.
 */
public final class ShortcutRegistry {

    public record Binding(ShortcutKey key, String label, Runnable action) {
    }

    private final Map<ShortcutKey, Binding> globalBindings = new ConcurrentHashMap<>();
    private final Map<ShortcutKey, Binding> screenBindings = new ConcurrentHashMap<>();

    public void registerGlobal(ShortcutKey key, String label, Runnable action) {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(action, "action must not be null");
        globalBindings.put(key, new Binding(key, label, action));
    }

    public void registerScreen(ShortcutKey key, String label, Runnable action) {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(action, "action must not be null");
        screenBindings.put(key, new Binding(key, label, action));
    }

    public void clearScreenBindings() {
        screenBindings.clear();
    }

    /**
     * Resolves screen-scoped bindings first, falling back to global bindings.
     */
    public Optional<Binding> resolve(ShortcutKey key) {
        Binding screen = screenBindings.get(key);
        if (screen != null) {
            return Optional.of(screen);
        }
        return Optional.ofNullable(globalBindings.get(key));
    }

    public boolean dispatch(ShortcutKey key) {
        Optional<Binding> binding = resolve(key);
        if (binding.isPresent()) {
            binding.get().action().run();
            return true;
        }
        return false;
    }
}
