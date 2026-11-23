package rndtest;

/**
 * The function under test: returns one random value as a string (decimal, hexadecimal or Base64;
 * see OutputFormat). Implement this with a public no-arg constructor to test compiled code:
 *
 *   java -cp "out;your-classes" rndtest.Main check --generator your.pkg.YourGenerator --required-bits 64
 */
public interface RndGenerator {
    String genRandom() throws Exception;
}
