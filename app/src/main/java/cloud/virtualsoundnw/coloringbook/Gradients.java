package cloud.virtualsoundnw.coloringbook;

/** Color math for the color strips. Plain Java, so it can be unit tested. */
final class Gradients {

    private Gradients() {
    }

    /**
     * The color a strip of evenly spaced colors shows at {@code t}, from 0 (the first color)
     * to 1 (the last), as an opaque ARGB int.
     */
    static int colorAt(int[] colors, float t) {
        t = Math.max(0f, Math.min(1f, t));
        float position = t * (colors.length - 1);
        int i = Math.min(colors.length - 2, (int) position);
        float f = position - i;
        int a = colors[i];
        int b = colors[i + 1];
        return 0xFF000000
                | mix(a >> 16, b >> 16, f) << 16
                | mix(a >> 8, b >> 8, f) << 8
                | mix(a, b, f);
    }

    private static int mix(int a, int b, float f) {
        a &= 0xFF;
        b &= 0xFF;
        return Math.round(a + (b - a) * f);
    }
}
