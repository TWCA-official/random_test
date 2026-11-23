package rndtest;

/**
 * Special functions needed by SP 800-22 (erfc, incomplete gamma, normal CDF).
 * igam/igamc follow the Cephes algorithms that the NIST reference suite (sts) also uses.
 */
public final class SpecialFunctions {
    private SpecialFunctions() {}

    private static final double MACHEP = 1.11022302462515654042E-16;
    private static final double MAXLOG = 7.09782712893383996732E2;
    private static final double BIG = 4.503599627370496e15;
    private static final double BIGINV = 2.22044604925031308085e-16;

    private static final double[] LANCZOS = {
        0.99999999999980993, 676.5203681218851, -1259.1392167224028,
        771.32342877765313, -176.61502916214059, 12.507343278686905,
        -0.13857109526572012, 9.9843695780195716e-6, 1.5056327351493116e-7
    };

    /** ln(Gamma(x)) for x > 0 (Lanczos approximation, g = 7). */
    public static double lgamma(double x) {
        if (x < 0.5) {
            return Math.log(Math.PI / Math.abs(Math.sin(Math.PI * x))) - lgamma(1 - x);
        }
        x -= 1;
        double a = LANCZOS[0];
        double t = x + 7.5;
        for (int i = 1; i < 9; i++) {
            a += LANCZOS[i] / (x + i);
        }
        return 0.5 * Math.log(2 * Math.PI) + (x + 0.5) * Math.log(t) - t + Math.log(a);
    }

    /** Regularised upper incomplete gamma function Q(a, x). */
    public static double igamc(double a, double x) {
        if (x <= 0 || a <= 0) {
            return 1.0;
        }
        if (x < 1.0 || x < a) {
            return 1.0 - igam(a, x);
        }
        double ax = a * Math.log(x) - x - lgamma(a);
        if (ax < -MAXLOG) {
            return 0.0;
        }
        ax = Math.exp(ax);

        double y = 1.0 - a;
        double z = x + y + 1.0;
        double c = 0.0;
        double pkm2 = 1.0;
        double qkm2 = x;
        double pkm1 = x + 1.0;
        double qkm1 = z * x;
        double ans = pkm1 / qkm1;
        double t;
        do {
            c += 1.0;
            y += 1.0;
            z += 2.0;
            double yc = y * c;
            double pk = pkm1 * z - pkm2 * yc;
            double qk = qkm1 * z - qkm2 * yc;
            if (qk != 0) {
                double r = pk / qk;
                t = Math.abs((ans - r) / r);
                ans = r;
            } else {
                t = 1.0;
            }
            pkm2 = pkm1;
            pkm1 = pk;
            qkm2 = qkm1;
            qkm1 = qk;
            if (Math.abs(pk) > BIG) {
                pkm2 *= BIGINV;
                pkm1 *= BIGINV;
                qkm2 *= BIGINV;
                qkm1 *= BIGINV;
            }
        } while (t > MACHEP);
        return clamp(ans * ax);
    }

    /** Regularised lower incomplete gamma function P(a, x). */
    public static double igam(double a, double x) {
        if (x <= 0 || a <= 0) {
            return 0.0;
        }
        if (x > 1.0 && x > a) {
            return 1.0 - igamc(a, x);
        }
        double ax = a * Math.log(x) - x - lgamma(a);
        if (ax < -MAXLOG) {
            return 0.0;
        }
        ax = Math.exp(ax);
        double r = a;
        double c = 1.0;
        double ans = 1.0;
        do {
            r += 1.0;
            c *= x / r;
            ans += c;
        } while (c / ans > MACHEP);
        return clamp(ans * ax / a);
    }

    /** Complementary error function. */
    public static double erfc(double x) {
        if (x >= 0) {
            return igamc(0.5, x * x);
        }
        return 2.0 - igamc(0.5, x * x);
    }

    /** Standard normal cumulative distribution function. */
    public static double phi(double x) {
        return 0.5 * erfc(-x / Math.sqrt(2.0));
    }

    /** P(X >= k) for X ~ Binomial(n, p). */
    public static double binomialUpperTail(int n, double p, int k) {
        if (k <= 0) {
            return 1.0;
        }
        if (k > n) {
            return 0.0;
        }
        double sum = 0;
        for (int i = k; i <= n; i++) {
            double logPmf = lgamma(n + 1.0) - lgamma(i + 1.0) - lgamma(n - i + 1.0)
                    + i * Math.log(p) + (n - i) * Math.log1p(-p);
            sum += Math.exp(logPmf);
        }
        return clamp(sum);
    }

    private static double clamp(double v) {
        if (v < 0) {
            return 0;
        }
        return Math.min(v, 1.0);
    }
}
