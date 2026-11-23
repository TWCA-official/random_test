package rndtest;

/** Discrete Fourier transform for arbitrary length (radix-2, plus Bluestein for other lengths). */
final class Fft {
    private Fft() {}

    /** Returns |X_k| for k = 0 .. n/2 - 1 where X is the DFT of x. */
    static double[] halfSpectrumMagnitude(double[] x) {
        int n = x.length;
        double[] re;
        double[] im;
        if (Integer.bitCount(n) == 1) {
            re = x.clone();
            im = new double[n];
            fft(re, im, false);
        } else {
            double[][] r = bluestein(x);
            re = r[0];
            im = r[1];
        }
        double[] mag = new double[n / 2];
        for (int i = 0; i < mag.length; i++) {
            mag[i] = Math.hypot(re[i], im[i]);
        }
        return mag;
    }

    /** In-place iterative radix-2 FFT; length must be a power of two. Inverse is scaled by 1/n. */
    static void fft(double[] re, double[] im, boolean inverse) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) {
                j ^= bit;
            }
            j ^= bit;
            if (i < j) {
                double t = re[i];
                re[i] = re[j];
                re[j] = t;
                t = im[i];
                im[i] = im[j];
                im[j] = t;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            int half = len >> 1;
            double ang = 2 * Math.PI / len * (inverse ? 1 : -1);
            double[] wr = new double[half];
            double[] wi = new double[half];
            for (int k = 0; k < half; k++) {
                wr[k] = Math.cos(ang * k);
                wi[k] = Math.sin(ang * k);
            }
            for (int i = 0; i < n; i += len) {
                for (int k = 0; k < half; k++) {
                    int a = i + k;
                    int b = a + half;
                    double xr = re[b] * wr[k] - im[b] * wi[k];
                    double xi = re[b] * wi[k] + im[b] * wr[k];
                    re[b] = re[a] - xr;
                    im[b] = im[a] - xi;
                    re[a] += xr;
                    im[a] += xi;
                }
            }
        }
        if (inverse) {
            for (int i = 0; i < n; i++) {
                re[i] /= n;
                im[i] /= n;
            }
        }
    }

    private static double[][] bluestein(double[] x) {
        int n = x.length;
        int m = Integer.highestOneBit(2 * n - 1);
        if (m < 2 * n - 1) {
            m <<= 1;
        }
        double[] wr = new double[n];
        double[] wi = new double[n];
        long mod = 2L * n;
        for (int k = 0; k < n; k++) {
            long k2 = ((long) k * k) % mod;
            double ang = Math.PI * k2 / n;
            wr[k] = Math.cos(ang);
            wi[k] = -Math.sin(ang);
        }
        double[] ar = new double[m];
        double[] ai = new double[m];
        double[] br = new double[m];
        double[] bi = new double[m];
        for (int k = 0; k < n; k++) {
            ar[k] = x[k] * wr[k];
            ai[k] = x[k] * wi[k];
        }
        br[0] = wr[0];
        bi[0] = -wi[0];
        for (int k = 1; k < n; k++) {
            br[k] = wr[k];
            bi[k] = -wi[k];
            br[m - k] = wr[k];
            bi[m - k] = -wi[k];
        }
        fft(ar, ai, false);
        fft(br, bi, false);
        for (int k = 0; k < m; k++) {
            double r = ar[k] * br[k] - ai[k] * bi[k];
            double i = ar[k] * bi[k] + ai[k] * br[k];
            ar[k] = r;
            ai[k] = i;
        }
        fft(ar, ai, true);
        double[] outR = new double[n];
        double[] outI = new double[n];
        for (int k = 0; k < n; k++) {
            outR[k] = ar[k] * wr[k] - ai[k] * wi[k];
            outI[k] = ar[k] * wi[k] + ai[k] * wr[k];
        }
        return new double[][] {outR, outI};
    }
}
