# random_test

[English](README.md) | 繁體中文

random_test 是一個自我檢測工具，用來檢查產生亂數的 function（例如憑證序號、token、識別碼）。
它以 NIST SP 800-22 Rev. 1a 的方法論檢測 Java 的 `String genRandom()` 方法，判斷每個回傳值是否
至少帶有 N bits 亂數（預設 64）。

適合寫了「取 8 bytes 亂數、轉成數字或字串」這類程式的開發人員，用來確認組裝過程
（byte 轉數字、有號／無號轉換、截短、取餘數、編碼……）有沒有讓亂度下降。除了 SP 800-22 的 15 項統計檢定，
工具還會做結構分析，以及針對可被預測產生器的附加檢查（`java.util.Random`、`ThreadLocalRandom`、
`SplittableRandom`、種子固定與種子取自時間）。

> **免責聲明：** 本工具依「現狀」提供，TAIWAN-CA Inc. 對其使用與結果不負任何責任。「通過」不代表
> 產生器安全，用於正式環境前請三思。詳見[免責聲明](#免責聲明)。

## 安裝

### 系統需求

- **JDK 17 以上。** 只有 JRE 不行：工具需要編譯受測的 `.java`。較舊的 JDK（8、11 等）會顯示錯誤訊息並停止。
- 無第三方相依。
- `check.bat` 僅支援 Windows。其他平台請執行
  `javac -encoding UTF-8 -d out src/rndtest/*.java` 與 `java -cp out rndtest.Main check <檔案> [N]`。

### 本機安裝

1. 安裝 JDK 17 以上，例如從 https://adoptium.net/ 下載，或使用作業系統的套件管理工具。

2. 下載專案：

    ```shell
    git clone <repository URL>
    cd random_test
    ```

不需要另外 build：`check.bat` 每次執行都會把工具編譯到 `out`（約數秒）。`build.bat` 只做編譯，使用相同的 JDK。

#### 使用哪一個 JDK

`check.bat` 依下列順序尋找 JDK：

1. 環境變數 `JAVA_HOME`（有設定就用它）；
2. 沒有的話，用 `check.bat` 開頭的 `JDK_PATH`；
3. 都沒有的話，用 `PATH` 中的 `java` 與 `javac`。

不想改環境變數、要指定自己的 JDK 時，請修改 `check.bat` 開頭這一行：

```bat
set "JDK_PATH=C:\Program Files\Java\jdk-21"
```

`JAVA_HOME` 優先：有設定 `JAVA_HOME` 時，`JDK_PATH` 不會生效。找不到合適的 JDK 時，
`check.bat` 會說明找過哪裡，並以結束碼 2 停止。

#### 更新

有新版本時，更新本機的專案：

```shell
git pull
```

下次執行 `check.bat` 時會自動重新編譯。各版本的變更見 [CHANGELOG.md](CHANGELOG.md)。

## 使用方式

`check.bat` 檢測一個 `.java` 檔並顯示報告，報告同時以 UTF-8 存到 `reports\<檔名>-report.txt`。
結束碼 0 = 通過，1 = 不通過，2 = 輸入有問題或找不到合適的 JDK。一次約 20–60 秒。

### check.bat

```
check.bat <檔案.java> [N] [選項]
```

| 參數／選項 | 說明 |
| --- | --- |
| `<檔案.java>` | 含受測 `String genRandom()` 方法的檔案（見[輸入檔格式](#輸入檔格式)） |
| `N` | 每個值至少要帶有幾 bits 亂數（預設 64） |
| `--lang zh` | 畫面與報告使用繁體中文（預設英文） |
| `--format dec\|hex\|base64` | 回傳字串的讀取方式（預設由前 1,000 個值自動判斷） |
| `--classpath a.jar;b.jar` | 受測檔案需要的其他 jar 或目錄，例如要呼叫 HSM |
| `--report <檔案>` | 報告存檔位置（預設 `reports\<檔名>-report.txt`） |
| `--samples <n>` | 第 1 部分呼叫 `genRandom()` 的次數（預設 200,000） |
| `--sequences <m>`／`--bits <n>` | SP 800-22 的序列數與每條序列的 bits 數（預設 100 與 1,048,576） |
| `--rounds <n>` | SP 800-22 檢定未達標時最多檢測幾批樣本（預設 3） |
| `--skip-nist` | 略過 SP 800-22（只做第 1 部分與附加檢查） |
| `--no-seed-search` | 略過附加檢查中的兩項窮舉搜尋（SHA1PRNG 種子、MD5 數字） |
| `--threads <n>` | 最多使用 n 個執行緒（預設使用全部處理器）；見 [CPU 使用](#cpu-使用) |

#### CPU 使用

SP 800-22 與附加檢查的兩項搜尋會使用全部處理器（8 核心／16 執行緒時，搜尋約 1.5 分鐘）。
工具一律以最低的執行緒優先權執行：瀏覽器等其他程式需要 CPU 時會優先取得，工具只用剩下的部分，
電腦閒置時則照常全速執行。若要一直保留部分處理器，可限制執行緒數，例如 `--threads 4`，
執行時間會依比例變長。`--no-seed-search` 可完全略過這兩項搜尋。

#### 輸入檔格式

唯一的要求是有這個方法（名稱、無參數、回傳型別固定；可見性不限，可為 static）：

```java
String genRandom()
```

接受兩種寫法：

1. **只有方法本體**（如 `test_case/` 的範例），可另外寫欄位與輔助方法。
   工具會自動包進一個 class，並 import `java.math.*`、`java.util.*`、`java.text.*`、
   `java.security.*`、`java.nio.*`、`java.time.*`。編譯錯誤的行號對應原檔案。
2. **完整的 class**（自行 import）。非 static 方法需要無參數建構子；
   需要其他 jar 時加 `--classpath a.jar;b.jar`（例如要呼叫 HSM）。

回傳的字串可以是：

| 格式 | 範例 | 讀取方式 |
| --- | --- | --- |
| 十進位 | `12345678901234567890` | 整數；出現 `-` 號會列為缺陷 |
| 十六進位 | `9f3a0c...` 或 `0x9F3A...` | 無號整數 |
| Base64／Base64url | `nzoM...` | 解碼後的 bytes 視為無號 big-endian 整數 |

格式由前 1,000 個值自動判斷，也可用 `--format dec|hex|base64` 指定。
bit 0 是轉換後整數的最低位；最長支援 1024 bits。

#### 執行範例

正確的寫法（`test_case/test_secure_random.java`）：

```
> check.bat test_case\test_secure_random.java --lang zh
========================================================================================
亂數亂度檢測報告
  工具版本 : 1.2.0
  受測程式 : test_case\test_secure_random.java
             只有方法本體，已包進內建外殼（自動 import java.math, java.util, java.text, java.security, java.nio, java.time）
  回傳格式 : 十進位整數（自動判斷）
  檢測時間 : 2026-11-23T12:32:29
  檢測要求 : 每個值至少 64 bits 亂度
========================================================================================
第 1 部分：結構分析
  ...
    樣本數 200,000   字串長度 14..20   最大 bit 長度 64
    RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR
    變動 bit 數 64   線性獨立 64   有偏差 0   相關的 bit 對 0   不均勻的 byte 0   碰撞 0
  觀察到的有效亂數 bit 數：64（要求：64）
  ...
  第 1 部分結果：通過

第 2 部分：對宣稱的 64-bit 亂數欄位執行 SP 800-22 Rev. 1a 統計檢定（全部 15 項）
  ...
  第 1 批樣本：1,638,400 個回傳值
  ...
  本批樣本未達標：NonOverlappingTemplate [000110111]、NonOverlappingTemplate [101111100]
  第 2 批樣本（新資料，1,638,400 個回傳值），重測先前未達標的檢定：
  ...
  沒有任何檢定在每一批樣本都未達標：先前的未達標屬於統計偶然。
  第 2 部分結果：通過

附加檢查：輸出是否可被預測（不屬於 SP 800-22）
  ...
          相同 0 / 1,000
  ...
          重複 0 次（偶然重複的期望值 2.4e-15）
  ...
    java.util.Random   nextBytes           自第 0 byte    可預測 0 / 400
    java.util.Random   nextInt / nextLong  自第 0 byte    可預測 0 / 400
    ThreadLocalRandom  nextLong            自第 0 byte    可預測 0 / 400
    SplittableRandom   nextLong            自第 0 byte    可預測 0 / 400
    SplittableRandom   nextBytes           自第 0 byte    可預測 0 / 400
    ThreadLocalRandom  nextBytes           自第 0 byte    可預測 0 / 799
    ThreadLocalRandom  nextInt             自第 0 byte    可預測 0 / 799
  SHA1PRNG 種子搜尋：試遍 [啟動時間, 啟動時間 + 2^31) 與 2^24 以下的每個種子
  ...
          0 / 300 次啟動可由種子算出
  MD5 搜尋：對 2^31 以下每個數字的十進位文字取 MD5，比對連續回傳值的低 64 bits
  ...
          0 / 400 個值可由數字算出
  結果 : 未偵測到（只涵蓋 java.util.Random、ThreadLocalRandom、SplittableRandom、種子固定與取自時間、以小範圍數字當種子的 SHA1PRNG、對 2^31 以下數字取 MD5；其他非密碼學亂數產生器仍可能無法發現）。

========================================================================================
總結論：通過。每個值帶有 64 bits 亂數（要求 >= 64），且通過 SP 800-22。
        警語：統計測試只能證明「不隨機（Non-random）」，無法證明「不可預測（Unpredictable）」。
        「通過」不代表亂數產生器在密碼學上安全；附加檢查只抓得到 java.util.Random、ThreadLocalRandom、
        SplittableRandom、種子固定與種子取自時間、以小範圍數字當種子的 SHA1PRNG、對 2^31 以下數字取 MD5，
        其他可被預測的產生器仍可能通過。亂數源請使用 SecureRandom 或 HSM。
========================================================================================
```

`java.util.Random` 能通過 SP 800-22，但會被附加檢查抓到（`test_case/test_java_random.java`）：

```
> check.bat test_case\test_java_random.java --lang zh
========================================================================================
亂數亂度檢測報告
  工具版本 : 1.2.0
  受測程式 : test_case\test_java_random.java
             只有方法本體，已包進內建外殼（自動 import java.math, java.util, java.text, java.security, java.nio, java.time）
  回傳格式 : 十進位整數（自動判斷）
  檢測時間 : 2026-11-23T12:33:26
  檢測要求 : 每個值至少 64 bits 亂度
========================================================================================
第 1 部分：結構分析
  ...
    樣本數 200,000   字串長度 14..20   最大 bit 長度 64
    RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR
    變動 bit 數 64   線性獨立 64   有偏差 0   相關的 bit 對 0   不均勻的 byte 0   碰撞 0
  觀察到的有效亂數 bit 數：64（要求：64）
  ...
  第 1 部分結果：通過

第 2 部分：對宣稱的 64-bit 亂數欄位執行 SP 800-22 Rev. 1a 統計檢定（全部 15 項）
  ...
  第 1 批樣本：1,638,400 個回傳值
  ...
  本批樣本未達標：RandomExcursionsVariant [x=-2]、RandomExcursionsVariant [x=-1]、Serial [P2]、NonOverlappingTemplate [010100011]
  第 2 批樣本（新資料，1,638,400 個回傳值），重測先前未達標的檢定：
  ...
  沒有任何檢定在每一批樣本都未達標：先前的未達標屬於統計偶然。
  第 2 部分結果：通過

附加檢查：輸出是否可被預測（不屬於 SP 800-22）
  ...
          相同 0 / 1,000
  ...
          重複 0 次（偶然重複的期望值 2.4e-15）
  ...
    java.util.Random   nextBytes           自第 0 byte    可預測 400 / 400  <- java.util.Random
    java.util.Random   nextInt / nextLong  自第 0 byte    可預測 0 / 400
    ThreadLocalRandom  nextLong            自第 0 byte    可預測 0 / 400
    SplittableRandom   nextLong            自第 0 byte    可預測 0 / 400
    SplittableRandom   nextBytes           自第 0 byte    可預測 0 / 400
    ThreadLocalRandom  nextBytes           自第 0 byte    可預測 0 / 799
    ThreadLocalRandom  nextInt             自第 0 byte    可預測 0 / 799
  SHA1PRNG 種子搜尋：試遍 [啟動時間, 啟動時間 + 2^31) 與 2^24 以下的每個種子
  ...
          略過：不需要，已可被預測
  MD5 搜尋：對 2^31 以下每個數字的十進位文字取 MD5，比對連續回傳值的低 64 bits
  ...
          略過：不需要，已可被預測
  結果 : 不通過。可被預測：java.util.Random。不是來自正確取種子的密碼學安全亂數產生器（CSPRNG）。

========================================================================================
總結論：不通過。輸出可被預測（附加檢查）：java.util.Random。
        請改用密碼學安全的亂數產生器，例如 java.security.SecureRandom 或 HSM，
        且不要給固定的種子。
        SP 800-22 結果：通過（統計檢定看不出這個問題）
        警語：統計測試只能證明「不隨機（Non-random）」，無法證明「不可預測（Unpredictable）」。
        「通過」不代表亂數產生器在密碼學上安全；附加檢查只抓得到 java.util.Random、ThreadLocalRandom、
        SplittableRandom、種子固定與種子取自時間、以小範圍數字當種子的 SHA1PRNG、對 2^31 以下數字取 MD5，
        其他可被預測的產生器仍可能通過。亂數源請使用 SecureRandom 或 HSM。
========================================================================================
```

標示 `...` 的部分在這裡省略；完整報告還包含每一項 SP 800-22 檢定的結果表（與 NIST 參考程式同格式）。

### selftest

驗證 15 項檢定的實作：重現 SP 800-22 第 2 章範例與附錄 B 的 P-value 到小數第 6 位。

```shell
java -cp out rndtest.Main selftest
```

### demo

對幾種故意寫錯的 64-bit 產生方式執行第 1 部分與附加檢查，顯示每一種都抓得到。

```shell
java -cp out rndtest.Main demo --lang zh
```

### file

對任意二進位檔執行 SP 800-22（每 byte 8 bits，高位在前），例如 HSM 匯出的亂數，或其他語言程式產生的亂數。
只執行 SP 800-22，沒有結構分析與附加檢查。

```shell
java -cp out rndtest.Main file random.bin
```

### version

```shell
java -cp out rndtest.Main version
```

以上指令使用 `out` 中已編譯的工具（先執行一次 `build.bat` 或任一次 `check.bat`）與 `PATH` 中的 `java`；
使用其他 JDK 時，請把 `java` 換成該 JDK 的完整路徑。不加參數執行 `java -cp out rndtest.Main` 可列出所有選項。

## 安全性聲明

**統計測試只能證明「不隨機（Non-random）」，無法證明「不可預測（Unpredictable）」。**

- 「通過」只代表在輸出中沒有發現統計上的缺陷，**不代表**亂數產生器在密碼學上安全、不可預測，
  也不代表可以用於金鑰、憑證序號、token 或其他安全用途。
- 工具只看得到回傳值，看不到產生器的內部狀態有多大、怎麼取種子、輸出能不能被推算回來。
  例如 `java.util.Random`（內部狀態只有 48 bits，看到幾個輸出就能預測後續）和
  `java.security.SecureRandom` 一樣會**通過** SP 800-22。因此工具另外加了針對 `java.util.Random`、
  `ThreadLocalRandom`、`SplittableRandom`、種子固定與種子取自時間的檢查（見[附加檢查](#附加檢查可被預測的產生器不屬於-sp-800-22)），但其他可被預測的產生器仍可能通過。
- 選用密碼學安全的亂數源（例如 `SecureRandom`、HSM、符合 SP 800-90A 的 DRBG）仍是使用者的責任。
  雜訊源的熵評估屬於 SP 800-90B，本工具不涵蓋。

## 檢測方法

**亂數夠不夠由第 2 部分的 SP 800-22 判定；第 1 部分是前置分析。**
回傳值可能含固定的部分（前綴、固定 bit），不能整串拿去檢定。所以先由第 1 部分找出亂數 bit 的位置，
再由第 2 部分對「宣稱的 N-bit 亂數欄位」執行 SP 800-22（N = 執行時指定的 bits 數）。

宣稱欄位的決定方式：實際會變動的 bit 就是亂數欄位；若不足 N 個，往相鄰的 bit 補足到 N 個
（先補欄位中間的空洞，再往高位補）。例如要求 64 bits、但只有 bit 62..0 在變，就檢定 bit 63..0；
其中固定不變的 bit 63 會讓 Frequency 等檢定不通過，「不足 64 bits」就是 SP 800-22 檢出來的。
第 1 部分另外回報 SP 800-22 不易發現的結構缺陷（見下表），有缺陷時同樣判不通過。

### 第 1 部分：結構分析

呼叫 `genRandom()` 20 萬次，會變動的 bit 只可能來自亂數源。

| 檢查 | 抓得到的問題 |
| --- | --- |
| 變動的 bit 數（只用來定位欄位，不足時交由第 2 部分判定） | 亂數被截短、被固定值蓋掉、有號轉換吃掉符號位 |
| 每個 bit 的 0/1 比例 | 某些 bit 偏向 0 或 1（例如對非 2 的次方取餘數） |
| 任兩 bit 的相關性、GF(2) 線性獨立數 | 位元重複、bit 之間有線性關係 |
| 每個 byte 的 256 值分布（卡方） | byte 值域不完整（例如永遠不出現 0x00） |
| 碰撞數 | 實際亂度遠低於預期，例如對很小的亂數取雜湊（對 31-bit 整數取 MD5，見 [Bugzilla 2090881](https://bugzilla.mozilla.org/show_bug.cgi?id=2090881)）；20 萬筆樣本約可抓到 35 bits 以下 |
| 格式 | 回傳值格式錯誤或為負數 |

### 附加檢查：可被預測的產生器（不屬於 SP 800-22）

下列產生器都能通過 SP 800-22，但可被預測。任一項檢查發現問題，總結論就是不通過，不論 SP 800-22 結果如何。

| 檢查 | 抓得到什麼 | 作法 |
| --- | --- | --- |
| 重新啟動 | **任何**產生器的固定種子：`SHA1PRNG` 在第一次取值前 `setSeed(固定值)`、Bouncy Castle `DigestRandomGenerator`／SP 800-90A DRBG 用固定種子、`FixedSecureRandom`、`new Random(42)` | 把 `.java` 從頭載入兩次（新的 class loader，static 欄位重新初始化），等同程式啟動兩次；兩次的前 1,000 個值必須不同 |
| 種子熵 | **任何**產生器的種子取自範圍小的來源，例如 `setSeed(System.currentTimeMillis())` | 連續從頭啟動 300 次，各取第一個值；同一毫秒內的啟動會產生相同的值，正確的產生器只會偶然重複 |
| `java.util.Random` | `nextBytes`、`nextInt`、`nextLong` | 只有 48-bit 狀態，每個 32-bit 輸出洩漏其中 32 bits；對每一對相鄰的 32-bit 片段試遍剩下的 2^16 種狀態（偶然算中機率 1/65,536） |
| `SplittableRandom` | `nextLong`、`nextBytes` | 輸出 = mix(種子)，種子每次加 gamma；反推 64-bit 混合函數，相鄰種子差值固定即可預測 |
| `ThreadLocalRandom` | `nextLong`、`nextInt`、`nextBytes` | 同上；32-bit 輸出（`nextInt`、`nextBytes`）缺的 32 bits 用搜尋補齊（2^32 種候選，約數秒） |
| SHA1PRNG 種子搜尋 | `SHA1PRNG` 第一次取值前以一個數字當全部種子，例如 2016 年前的 EJBCA：`setSeed(Math.abs(時間 + this.hashCode()))`（[Bugzilla 2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752)）；hashCode 讓每次啟動都不同，種子熵檢查抓不到 | 試遍 [開始時間 − 60 秒, 結束時間 + 2^31) 與 2^24 以下的每個種子，把第一個輸出（原樣、最高位元清除、有號數取 `abs()`、或前面有前綴）與 300 次啟動的第一個值比對；有 2 次啟動可由種子算出即不通過 |
| MD5 搜尋 | 對 2^31 以下數字的十進位文字取 MD5，例如 SHECA 的計數器（[Bugzilla 2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752)）或 31-bit 亂數（[2090881](https://bugzilla.mozilla.org/show_bug.cgi?id=2090881)） | 算出全部 2^31 個摘要，比對連續回傳值的低 64 bits（摘要第 8..15 byte，摘要截成 8 bytes 時為第 0..7 byte）；有 2 個值可由數字算出即不通過，報告會註明數字是否為計數器 |

這兩項搜尋是窮舉，使用全部處理器（8 核心／16 執行緒合計約 1.5 分鐘）；只在其他檢查都沒發現問題時才執行，可用 `--no-seed-search` 關閉。

工具取連續 1,000 個回傳值，依各產生器的輸出順序、從每個 byte 位置起切成 32/64-bit 片段，
所以亂數部分不必對齊（例如前面還有一個 byte 的前綴）；某種切法有一半以上的相鄰片段被算中，就判定可被預測。

不涵蓋：
- `Math.random()`、`SplittableRandom.nextInt`
- JDK 17 起的 `RandomGenerator` 演算法（`L64X128MixRandom`、`Xoshiro256PlusPlus` 等）
- 種子可猜、每次啟動都不同，且不是搜尋範圍內的 `SHA1PRNG` 種子，例如 `System.nanoTime()`，或以時間當種子的其他 DRBG
- DRBG 只取一次高熵種子，但被 VM 快照重複或從不重新取種子（Bugzilla 2085752 對 `BCSP800Hybrid` 的質疑）：從輸出看不出來

### 第 2 部分：SP 800-22 Rev. 1a

| 項目 | 作法 | 依據 |
| --- | --- | --- |
| 受測位元流 | 每個回傳值取宣稱的 N-bit 亂數欄位（MSB 在前），依產生順序串接 | |
| 檢定 | 全部 15 項，共 188 個 P-value | 第 2 章 |
| 序列長度 n | 2^20 = 1,048,576 bits（≥ 10^6） | 各檢定的輸入長度建議 |
| 序列數 m | 100（≥ 55，均勻性檢定才有意義） | 4.2.2 |
| 顯著水準 α | 0.01 | 第 4 章 |
| 參數 | BlockFrequency M=128、Template m=9、ApproximateEntropy m=10、Serial m=16、LinearComplexity M=500 | NIST 參考程式預設值 |
| 判讀 1 | 通過比例 ≥ (1-α) - 3√(α(1-α)/m)，m=100 時為 97/100 | 4.2.1 |
| 判讀 2 | P-value 均勻性 P-value_T ≥ 0.0001 | 4.2.2 |
| 未達標時 | 以新樣本重測該檢定，最多 3 批；每一批都未達標才判定不通過 | 4.2：以不同樣本區分統計偶然與真正的非隨機 |

報告表格與 NIST 參考程式的 `finalAnalysisReport` 同格式（C1–C10、P-VALUE、PROPORTION）。
188 列中，完美的亂數源平均也會有約 3 列在單一樣本未達標，所以常會看到重測；這是正常現象。
實作正確性可用 `java -cp out rndtest.Main selftest` 驗證：會重現 SP 800-22 第 2 章範例與附錄 B
（e 的前 100 萬 bit）的 P-value 到小數第 6 位。

## 測試案例

`test_case` 資料夾內每個 case 一個「只有方法本體」的 `.java`，可用 `check.bat test_case\<檔案>` 執行（N = 64）。
只有 `test_secure_random.java` 是正確寫法，其餘工具都會判定不通過。

| 檔案 | 產生方式 | 問題 | 由哪一項抓到 |
| --- | --- | --- | --- |
| `test_secure_random.java` | `SecureRandom` 取 8 bytes | 無（正確寫法） | 通過 |
| `test_secure_random_abs.java` | `SecureRandom` 取 8 bytes，再 `new BigInteger(bytes).abs()`（TWCA，[Bugzilla 2087918](https://bugzilla.mozilla.org/show_bug.cgi?id=2087918)） | 有號轉換：bit 63 永遠是 0，只剩 63 bits | SP 800-22（第 2 部分） |
| `test_secure_random_4bytes.java` | `SecureRandom` 只取 4 bytes | 只有 32 bits | 第 1 部分（只有 32 個 bit 在變、碰撞）與 SP 800-22 |
| `test_secure_random_dup.java` | 4 個亂數 byte 重複兩次 | 只有 32 bits，但每個 bit 看起來都平衡 | 第 1 部分（bit 相關、GF(2) 線性獨立數、碰撞）與 SP 800-22 |
| `test_secure_random_nozero.java` | 每個 byte 遇到 0x00 就重抽 | 永遠不會出現 0x00 | 第 1 部分（byte 卡方）與 SP 800-22 |
| `test_secure_random_mod10.java` | `nextLong()` 對 10^18 取餘數 | 值域不是 2 的次方，高位有偏差 | 第 1 部分（bit 偏差）與 SP 800-22 |
| `test_java_random.java` | `java.util.Random.nextBytes` 取 8 bytes | 可被預測（48-bit 狀態） | 附加檢查：`java.util.Random` |
| `test_java_random_nextlong.java` | `java.util.Random.nextLong()` | 可被預測（48-bit 狀態） | 附加檢查：`java.util.Random` |
| `test_thread_local_random.java` | `ThreadLocalRandom.nextBytes` 取 8 bytes | 可被預測 | 附加檢查：`ThreadLocalRandom` |
| `test_thread_local_random_nextlong.java` | `ThreadLocalRandom.nextLong()` | 可被預測 | 附加檢查：`ThreadLocalRandom` |
| `test_splittable_random.java` | `SplittableRandom.nextBytes` 取 8 bytes | 可被預測 | 附加檢查：`SplittableRandom` |
| `test_splittable_random_nextlong.java` | `SplittableRandom.nextLong()` | 可被預測 | 附加檢查：`SplittableRandom` |
| `test_sha1prng_fixed_seed.java` | `SHA1PRNG` 第一次取值前 `setSeed(12345L)` | 每次啟動都產生相同的值 | 附加檢查：重新啟動 |

取自 Bugzilla 憑證序號事故的 case：

| 檔案 | 事故 | 產生方式 | 由哪一項抓到 |
| --- | --- | --- | --- |
| `test_md5_31bit.java` | [2090881](https://bugzilla.mozilla.org/show_bug.cgi?id=2090881) SHECA | 對 31-bit 亂數整數取 MD5，再改第一個 byte | 第 1 部分（碰撞）與附加檢查：MD5 搜尋 |
| `test_md5_counter.java` | [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) SHECA | 對計數器的十進位文字取 MD5，再改第一個 byte | 附加檢查：MD5 搜尋 |
| `test_sha1prng_time_seed.java` | [2096163](https://bugzilla.mozilla.org/show_bug.cgi?id=2096163) BJCA | `SHA1PRNG` 用熵不足的種子（這裡用時間）初始化 | 附加檢查：種子熵 |
| `test_sha1prng_time_hash_seed.java` | [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) BJCA、GDCA、SECOM、SSL.com、TunTrust 等 | 2016 年前的 EJBCA：`SHA1PRNG` 先 `setSeed(Math.abs(時間 + this.hashCode()))`，16 octets，`abs()` 寫法 | 附加檢查：SHA1PRNG 種子搜尋 |
| `test_java_random_biginteger.java` | [2085769](https://bugzilla.mozilla.org/show_bug.cgi?id=2085769) Certigna | 同一個 `java.util.Random`：第一個 byte `1 + nextInt(127)`，其餘 `new BigInteger(152, random)` | 附加檢查：`java.util.Random`（自第 1 byte） |
| `test_snowflake_random.java` | [2090925](https://bugzilla.mozilla.org/show_bug.cgi?id=2090925) CFCA | 固定前綴 + Snowflake ID（時間、機器、序號）+ 52 bits `SecureRandom` | 第 1 部分（bit 偏差、相關）與 SP 800-22 |
| `test_secure_random_abs.java` | [2087918](https://bugzilla.mozilla.org/show_bug.cgi?id=2087918) TWCA | 64-bit `SecureRandom` 值被當成有號整數再取 `abs()`：bit 63 永遠是 0，只剩 63 bits | SP 800-22 |
| `test_date_counter_24bit.java` | [2087236](https://bugzilla.mozilla.org/show_bug.cgi?id=2087236) TWCA | `0x40` + 日期（YYYYMMDD）+ 補零 + 16-bit 計數器 + 24 bits `SecureRandom` | 第 1 部分（只有 40 個 bit 在變、bit 偏差與相關）與 SP 800-22 |
| `test_sequential_40bit.java` | [2087990](https://bugzilla.mozilla.org/show_bug.cgi?id=2087990) SECOM | 32-bit 流水號 + 40 bits `SecureRandom` | 第 1 部分（只有 56 bits 亂數、bit 偏差）與 SP 800-22 |

[2093236](https://bugzilla.mozilla.org/show_bug.cgi?id=2093236)（BJCA，OCSP responder 拒絕 32 bytes 的 nonce）是 OCSP 請求處理的問題，
與產生亂數無關，所以沒有對應的 case。

可被預測的產生器（`java.util.Random`、`ThreadLocalRandom`、`SplittableRandom`、種子固定或取自時間）與 MD5 那一例
都能通過 SP 800-22：單靠統計檢定看不出這些問題。

`demo` 指令會用幾種故意寫錯的 64-bit 產生方式示範結構分析與附加檢查：
- 只取 4 bytes、排除 0x00、重複 bytes
- `new BigInteger(bytes).abs()`、對 10^18 取餘數
- `java.util.Random`、`ThreadLocalRandom`、`SplittableRandom` 的 `nextBytes`／`nextLong`
- 固定種子的 `SHA1PRNG`
- 對 31-bit 整數取 MD5（同 Bugzilla 2090881）

## 限制

- **只支援 JDK 17 以上。** JDK 的選擇方式（`JAVA_HOME`，或 `check.bat` 中的 `JDK_PATH`）見[系統需求](#系統需求)。
- **只支援 Java。** `check` 執行的是 Java 的 `String genRandom()`。其他語言（C#、Python、C、
  JavaScript 等）的程式要先改寫成 Java；或把產生的亂數寫成二進位檔，用 `file` 指令檢測
  （只有 SP 800-22，沒有結構分析與附加檢查）。
- **改寫成 Java 時，要保留原本的亂數源。** 附加檢查認得的是 Java 的產生器（`java.util.Random`、
  `ThreadLocalRandom`、`SplittableRandom`）。原程式若用 C# `System.Random`、Python `random`
  （Mersenne Twister）、C `rand()`、JavaScript `Math.random()`，改成 Java 的產生器就變成在測 Java
  的版本，不是原程式；而這些非 Java 的產生器，附加檢查也認不出來。結構分析、碰撞數與 SP 800-22
  則與語言無關。
- 統計檢定只能否證，不能證明。「有 N bits 亂數」的結論來自：N 個 bit 都在變、各自無偏、兩兩無關、
  線性獨立，且位元流通過 SP 800-22；20 萬筆零碰撞單獨只能證明約 32 bits，所以「對小亂數取雜湊」
  只抓得到約 35 bits 以下。
- 附加檢查只抓得到[附加檢查](#附加檢查可被預測的產生器不屬於-sp-800-22)一節列出的產生器與種子錯誤；其他可被預測的產生器仍可能通過（見[安全性聲明](#安全性聲明)）。
- 種子熵檢查需要在同一個程序內快速、重複地啟動；初始化很慢的產生器（例如要登入 HSM）或以
  `System.nanoTime()` 當種子的情況抓不到。
- SP 800-22 是統計檢定套件；熵評估（SP 800-90B）不在本工具範圍。

## 問題回報

發現 bug 或其他問題，請建立 issue。特別是：某種可被預測、或亂數 bits 不足的產生方式卻被判定通過，
且不在[限制](#限制)已列出的情況中，請附上 `.java` 檔與報告一併回報。

## 貢獻

歡迎提出 issue 與 pull request。新增檢查項目時，請在 `test_case/` 加入對應的範例檔、在[測試案例](#測試案例)
加一列，並確認 `selftest` 與 `demo` 仍然通過。貢獻內容依 MIT License 授權。各版本的變更記錄於 [CHANGELOG.md](CHANGELOG.md)。

## 免責聲明

本工具僅是一個自我檢測工具。

- **不提供保證。** 本工具依「現狀」提供，不提供任何明示或默示的保證，包括適用於特定目的、
  結果正確或沒有錯誤。
- **不負任何責任。** 對於使用本工具或其結果所做的任何決定，或直接、間接造成的任何損失或損害，
  TAIWAN-CA Inc. 與貢獻者一概不負責任，包括工具判定「通過」、但事後證明不安全的亂數產生器。
- **不是認證。** 檢測結果僅為自我檢測用的統計參考，不構成對 SP 800-22、FIPS 140、Common Criteria、
  CA/Browser Forum 規範或任何其他標準的認證、稽核或符合性評鑑，也不能取代程式碼審查、
  安全評估或稽核。
- **用於正式環境（production）前請三思。** 不要只憑「通過」就把亂數產生器，或任何會產生金鑰、
  憑證序號、token 等安全相關數值的系統上線。「通過」無法證明產生器不可預測
  （見[安全性聲明](#安全性聲明)與[限制](#限制)）。
- **工具會執行你提供的程式。** 工具以目前使用者的權限編譯並執行受測的 `.java`。請只檢測你信任的程式碼，
  也不要在正式環境、或連接正式金鑰與 HSM 的環境中執行。

使用本工具即表示你接受上述條款。另請參閱[授權條文](LICENSE)。

## 授權

Copyright (c) 2026 TAIWAN-CA Inc.，採用 [MIT License](LICENSE) 授權。

任何人都可以為任何目的（含商業用途）使用、複製、修改、合併、發布、散布、再授權及販售本工具，
只要在所有複本中保留著作權聲明與授權條文。本工具依「現狀」提供，不提供任何保證，
TAIWAN-CA Inc. 不負任何責任（見[免責聲明](#免責聲明)）。

`nistspecialpublication800-22r1a.pdf` 是 NIST 的出版品，僅供參考，不在本授權範圍內。
