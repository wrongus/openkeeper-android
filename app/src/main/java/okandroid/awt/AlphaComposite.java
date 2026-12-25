package okandroid.awt;

/** Only SRC with a constant alpha is supported, which is all the game uses. */
public final class AlphaComposite {

    public static final int SRC = 2;
    final float alpha;

    private AlphaComposite(float alpha) {
        this.alpha = alpha;
    }

    public static AlphaComposite getInstance(int rule, float alpha) {
        if (rule != SRC) {
            throw new UnsupportedOperationException("Composite rule " + rule);
        }
        return new AlphaComposite(alpha);
    }
}
