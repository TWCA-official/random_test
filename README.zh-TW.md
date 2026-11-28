# random_test

[English](README.md) | 繁體中文

random_test 是一個自我檢測工具，用來檢查產生亂數的 function（例如憑證序號、token、識別碼）。
它執行 Java 的 `String genRandom()` 方法，判斷每個回傳值是否符合 Baseline Requirements 對序號的那一句要求：
*「MUST be a non-sequential number greater than zero (0) and less than 2¹⁵⁹ containing at least 64 bits of
output from a CSPRNG」*。檢測方法依據 NIST：統計檢定用 SP 800-22 Rev. 1a，什麼是正確取種子的產生器則依
SP 800-90A Rev. 1 與 SP 800-90B（見[檢測依據與方法論](#檢測依據與方法論)）。

適合寫了「取 8 bytes 亂數、轉成數字或字串」這類程式的開發人員，用來確認組裝過程
（byte 轉數字、有號／無號轉換、截短、取餘數、編碼……）有沒有讓亂度下降。除了 SP 800-22 的 15 項統計檢定，
工具還會做結構分析，以及針對可被預測產生器的附加檢查（`java.util.Random`、`ThreadLocalRandom`、
`SplittableRandom`、種子固定與種子取自時間、2016 年前 EJBCA 的 SHA1PRNG 種子、對計數器或時間取 MD5／SHA-1／SHA-256），
並列出曾造成 CA 事故的程式寫法（原始碼提示）。

> **適用範圍：** 工具檢測的是**產生器的原始碼**（`String genRandom()`），不是已簽發的憑證。
> 要有產生序號（或其他亂數）的程式碼，才能用本工具檢測；使用廠商產品、拿不到原始碼時，
> 請向廠商確認產生方式。工具抓得到與抓不到的情況見[附加檢查](#附加檢查可被預測的產生器不屬於-sp-800-22)與[限制](#限制)。

> **免責聲明：** 本工具依「現狀」提供，TAIWAN-CA Inc. 對其使用與結果不負任何責任。「通過」不代表
> 產生器安全，用於正式環境前請三思。詳見[免責聲明](#免責聲明)。

## 快速開始

### 步驟 1. 準備 JDK 17 以上，下載工具

```shell
git clone https://github.com/TWCA-official/random_test.git
cd random_test
```

JDK 可從 https://adoptium.net/ 下載；`check.bat` 會自動尋找（見[使用哪一個 JDK](#使用哪一個-jdk)）。

### 步驟 2. 把你的程式貼進範本

在 `random_test` 資料夾建立 `MySerial.java`，把正式環境產生序號的程式貼進 `genRandom()`，最後回傳字串
（十進位、十六進位或 Base64 都可以）：

```java
// 可以宣告欄位，例如共用的 SecureRandom
SecureRandom rnd = new SecureRandom();

String genRandom() {
    // ↓ 換成你的程式
    byte[] b = new byte[8];
    rnd.nextBytes(b);
    return new BigInteger(1, b).toString();
}
```

- `java.math`、`java.util`、`java.security`、`java.nio`、`java.text`、`java.time` 已自動 import。
- **照正式環境的寫法原樣貼上**，包括 `SecureRandom` 怎麼建立、有沒有 `setSeed()`、怎麼轉成數字。
  改寫成「比較乾淨」的版本，測到的就不是正式的程式。
- 已經是完整的 class 也可以直接用（見[輸入檔格式](#輸入檔格式)）。

### 步驟 3. 依你的程式類型，複製對應的指令

| 你的程式 | 可對照的範例 | 指令 |
| --- | --- | --- |
| `SecureRandom` 取 bytes，轉成數字或十六進位 | `test_case/test_secure_random.java` | `check.bat MySerial.java --lang zh` |
| `new BigInteger(159, SecureRandom)`（例如 EJBCA 序號 20 octets） | `test_case/test_ok_ejbca_159bit.java` | `check.bat MySerial.java --lang zh` |
| 固定前綴（日期、CA 代碼）＋ 亂數 | `test_case/test_ok_date_prefix_64bit.java` | `check.bat MySerial.java --lang zh` |
| 宣稱超過 64 bits 亂數（例如 128） | `test_case/test_ok_uuid.java`（UUID 為 122） | `check.bat MySerial.java 128 --lang zh` |
| 要呼叫 HSM、Bouncy Castle 等外部 jar | — | `check.bat MySerial.java --lang zh --classpath "C:\lib\bcprov.jar;C:\lib\hsm.jar"` |
| 不是憑證序號（token、nonce、DCV 亂數值） | — | `check.bat MyToken.java 128 --no-range-check --lang zh` |

不確定屬於哪一種，就用第一行：`check.bat MySerial.java --lang zh`。

**Linux／macOS**（沒有 `check.bat`；參數相同，`--classpath` 改用 `:` 分隔）：

```shell
cd random_test
javac -encoding UTF-8 -d out src/rndtest/*.java
java -cp out rndtest.Main check MySerial.java --lang zh
```

### 步驟 4. 看結果

- 正確的程式約 4–5 分鐘跑完；有問題的程式多半 1 分鐘內就被抓到，靠種子搜尋才抓得到的則同樣要 4–5 分鐘。
- 看報告結尾的 **`總結論：通過`** 或 **`總結論：不通過`**。不通過時，報告會寫出原因
  （例如 `可被預測：java.util.Random`、還原出的種子），「原始碼提示」會列出相關寫法的行號與 Bugzilla 事故。
- 報告同時存到 `reports\MySerial-report.txt`。
- 「通過」代表沒有發現已知的瑕疵模式，不代表產生器一定安全；請搭配原始碼審查（見[安全性聲明](#安全性聲明)）。

其他參數與更多範例見[什麼情況要下什麼參數？範例](#什麼情況要下什麼參數範例)。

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
    git clone https://github.com/TWCA-official/random_test.git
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
結束碼 0 = 通過，1 = 不通過，2 = 輸入有問題或找不到合適的 JDK。沒有任何檢查發現問題時（正確的產生器就是如此），一次約 4–5 分鐘，其中約 3.5 分鐘是最後的窮舉搜尋（16 執行緒實測；時鐘種子搜尋另需數秒）；加 `--no-seed-search` 約 20–60 秒。在快速檢查就被抓到的程式約 20–60 秒。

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
| `--no-seed-search` | 略過附加檢查中的搜尋（時鐘種子、SHA1PRNG 種子、MD5／SHA-1／SHA-256 數字） |
| `--no-range-check` | 受測的值不是憑證序號：不檢查 0 < 值 < 2^159 |
| `--threads <n>` | 最多使用 n 個執行緒（預設使用全部處理器）；見 [CPU 使用](#cpu-使用) |

#### CPU 使用

SP 800-22 與附加檢查的搜尋會使用全部處理器（16 執行緒時搜尋約 3.5 分鐘）。工具一律以最低的執行緒優先權執行：
瀏覽器等其他程式需要 CPU 時會優先取得，工具只用剩下的部分，電腦閒置時則照常全速執行。若要一直保留部分處理器，
可限制執行緒數，例如 `--threads 4`，執行時間會變長。`--no-seed-search` 可完全略過搜尋（使用前請先看下面的提醒）。

#### 什麼情況要下什麼參數？範例

順序是先寫檔案、再寫 N、最後才是選項：`check.bat <檔案.java> [N] [選項]`。
報告開頭的「受測程式」那一行會顯示實際檢測的檔案。

以下範例都用 `test_case/` 裡的檔案；時間為 16 執行緒實測。

**1. 檢查序號產生程式（大部分情況不用加任何參數）。** 程式寫好後的最終檢查，一定要用不加參數的方式跑一次。

```
check.bat test_case\test_secure_random.java
```

約 4–5 分鐘後判定通過；報告顯示在畫面上，也存到 `reports\test_secure_random-report.txt`。

**2. 要中文報告，並存到指定位置。**

```
check.bat test_case\test_secure_random.java --lang zh --report D:\audit\serial-check-2026-11.txt
```

**3. 回傳值超過 64 bits，想確認實際有幾 bits 亂數：指定 N。** UUID v4 有 122 bits 亂數：

```
check.bat test_case\test_ok_uuid.java 122
check.bat test_case\test_ok_uuid.java 128
```

第一行通過；第二行不通過：只有 122 個 bit 會變動，宣稱的 128-bit 欄位含 6 個固定 bit，SP 800-22 不通過（約 3.5 分鐘）。

**4. 程式還在寫，想先快速看一下：`--skip-nist --no-seed-search`。**

```
check.bat test_case\test_java_random.java --skip-nist --no-seed-search
```

約 8 秒就判定不通過（`java.util.Random`）。**但這個模式下的「通過」不算數。** 種子取自時間這類問題，正是靠搜尋抓到的：

```
check.bat test_case\test_sha1prng_time_hash_seed_top.java --no-seed-search
```

這行約 30 秒就判定通過，但這正是 BJCA、GDCA、SECOM 那種可被預測的產生器（Bugzilla 2096163、2087677、2096366）；
拿掉 `--no-seed-search` 就會被 SHA1PRNG 種子搜尋判定不通過。要採信結果前，請用不加這些參數的方式再跑一次（範例 1）。

**5. 跑很久的時候，電腦還要做別的事：`--threads`。**

```
check.bat test_case\test_secure_random.java --threads 4
```

**6. 報告的「回傳格式」判斷錯誤：`--format`。** 工具依前 1,000 個值自動判斷格式；
若判斷錯誤（例如十六進位的值剛好都像十進位），用這個參數指定。

```
check.bat test_case\test_ok_ejbca_159bit.java --format hex
```

**7. 程式要用到其他 jar（HSM 函式庫、Bouncy Castle 等），或是完整的類別：`--classpath`。**
清單請加引號，因為 `;` 是分隔符號。

```
check.bat C:\work\MySerialGenerator.java --classpath "C:\work\lib\bcprov.jar;C:\work\lib\hsm.jar"
```

**8. 受測的不是憑證序號（token、nonce、DCV 亂數值）：`--no-range-check`。**
序號必須大於 0 且小於 2¹⁵⁹；256-bit 的 token 超過這個範圍，不加這個參數會判定不通過。
值需要超過 64 bits 時一併指定 N：

```
check.bat C:\work\MyToken.java 128 --no-range-check
```

**9. 用較少樣本做實驗：`--samples`、`--sequences`、`--bits`、`--rounds`。** 數字越小跑得越快，但偵測力也越低；
SP 800-22 至少需要 55 條序列（4.2.2）。正式檢查請用預設值。

```
check.bat test_case\test_secure_random_abs.java --samples 50000 --sequences 55 --rounds 1
```

約 3 分鐘判定不通過（SP 800-22）。

**10. 用批次檔一次檢查多個檔案：看結束碼。** `check.bat` 通過回傳 0、不通過回傳 1、輸入有問題（例如檔案不存在）回傳 2。
在 `.bat` 檔裡要用 `call`，迴圈變數寫成 `%%f`：

``` bat
@echo off
for %%f in (test_case\test_java_random*.java test_case\test_sha1prng_fixed_seed.java) do (
  call check.bat %%f > nul
  if errorlevel 2 (echo %%f ERROR) else if errorlevel 1 (echo %%f FAIL) else (echo %%f PASS)
)
```

每個報告一樣會存到 `reports\`。上面這 4 個檔案都會顯示 FAIL。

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
  工具版本 : 1.3.1
  受測程式 : test_case\test_secure_random.java
             只有方法本體，已包進內建外殼（自動 import java.math, java.util, java.text, java.security, java.nio, java.time）
  回傳格式 : 十進位整數（自動判斷）
  檢測時間 : 2026-11-23T12:32:29
  檢測要求 : 每個值至少 64 bits 亂度
  檢測依據 : TLS BR 7.1.2 serialNumber：「MUST be a non-sequential number greater than zero (0)
             and less than 2^159 containing at least 64 bits of output from a CSPRNG」
  檢測方法 : NIST SP 800-22 Rev. 1a（統計檢定；1.1.2：種子不可由輸出推得）、
             SP 800-90A Rev. 1 8.6（DRBG 取種子）、SP 800-90B 3.1.4（重新啟動測試）
========================================================================================
第 1 部分：結構分析
  ...
    樣本數 200,000   字串長度 14..20   最大 bit 長度 64
    RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR
    變動 bit 數 64   線性獨立 64   有偏差 0   相關的 bit 對 0   不均勻的 byte 0   碰撞 0
  觀察到會變動的 bit 數：64（要求：64）
  這是上限：計數器、時間欄位的 bit 也會變動；實際有多少是亂數由第 2 部分的 SP 800-22 判定。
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
  時鐘種子搜尋：每次啟動期間的時鐘讀數（毫秒、秒、微秒、nanoTime；數字、十進位文字或
          yyyyMMddHHmmss[SSS]）逐一當成 SHA1PRNG 種子或 MD5／SHA-1／SHA-256 的輸入，
          比對該次啟動的第一個值（取時間範圍最窄的 8 次啟動）。
          0 / 8 次啟動可由時鐘算出
  SHA1PRNG 種子搜尋：試遍 [啟動時間, 啟動時間 + 2^31) 與 2^24 以下的每個種子
  ...
          0 / 300 次啟動可由種子算出
  MD5 搜尋：對 2^31 以下每個數字的十進位文字取 MD5，比對連續回傳值的低 64 bits
  ...
          0 / 400 個值可由數字算出
  SHA-1 / SHA-256 搜尋：同上，改用 SHA-1 與 SHA-256（完整摘要或截成 8..32 bytes），
          MD5 沒有算中時才執行。
          0 / 400 SHA-1 個值可由數字算出
          0 / 400 SHA-256 個值可由數字算出
  結果 : 未偵測到（只涵蓋 java.util.Random、ThreadLocalRandom、SplittableRandom、種子固定與取自時間、啟動時讀取時鐘當種子或雜湊輸入、以小範圍數字當種子的 SHA1PRNG、對 2^31 以下數字取 MD5／SHA-1／SHA-256；其他非密碼學亂數產生器仍可能無法發現）。

原始碼提示（從程式碼找出、供審查者參考；不影響判定結果）
  無

========================================================================================
總結論：通過。每個值帶有 64 bits 亂數（要求 >= 64），且通過 SP 800-22。
        警語：統計測試只能證明「不隨機（Non-random）」，無法證明「不可預測（Unpredictable）」。
        「通過」不代表亂數產生器在密碼學上安全；附加檢查只抓得到 java.util.Random、ThreadLocalRandom、
        SplittableRandom、種子固定與種子取自時間、以小範圍數字當種子的 SHA1PRNG、對 2^31 以下數字取 MD5／SHA-1／SHA-256，
        以及啟動時讀取時鐘當種子或雜湊輸入。其他可被預測的產生器、只在啟動時取一次種子的 DRBG、
        虛擬機快照還原後狀態重複等問題仍可能通過（見上方原始碼提示）。亂數源請使用 SecureRandom 或 HSM
        （SP 800-90A Rev. 1 8.6.3、8.6.5：種子須來自核可的亂數源，熵至少等於安全強度）。
========================================================================================
```

`java.util.Random` 能通過 SP 800-22，但會被附加檢查抓到（`test_case/test_java_random.java`）：

```
> check.bat test_case\test_java_random.java --lang zh
========================================================================================
亂數亂度檢測報告
  工具版本 : 1.3.1
  受測程式 : test_case\test_java_random.java
             只有方法本體，已包進內建外殼（自動 import java.math, java.util, java.text, java.security, java.nio, java.time）
  回傳格式 : 十進位整數（自動判斷）
  檢測時間 : 2026-11-23T12:33:26
  檢測要求 : 每個值至少 64 bits 亂度
  檢測依據 : TLS BR 7.1.2 serialNumber：「MUST be a non-sequential number greater than zero (0)
             and less than 2^159 containing at least 64 bits of output from a CSPRNG」
  檢測方法 : NIST SP 800-22 Rev. 1a（統計檢定；1.1.2：種子不可由輸出推得）、
             SP 800-90A Rev. 1 8.6（DRBG 取種子）、SP 800-90B 3.1.4（重新啟動測試）
========================================================================================
第 1 部分：結構分析
  ...
    樣本數 200,000   字串長度 14..20   最大 bit 長度 64
    RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR RRRRRRRR
    變動 bit 數 64   線性獨立 64   有偏差 0   相關的 bit 對 0   不均勻的 byte 0   碰撞 0
  觀察到會變動的 bit 數：64（要求：64）
  這是上限：計數器、時間欄位的 bit 也會變動；實際有多少是亂數由第 2 部分的 SP 800-22 判定。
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
  時鐘種子搜尋：每次啟動期間的時鐘讀數（毫秒、秒、微秒、nanoTime；數字、十進位文字或
          yyyyMMddHHmmss[SSS]）逐一當成 SHA1PRNG 種子或 MD5／SHA-1／SHA-256 的輸入，
          比對該次啟動的第一個值（取時間範圍最窄的 8 次啟動）。
          略過：不需要，已可被預測
  SHA1PRNG 種子搜尋：試遍 [啟動時間, 啟動時間 + 2^31) 與 2^24 以下的每個種子
  ...
          略過：不需要，已可被預測
  MD5 搜尋：對 2^31 以下每個數字的十進位文字取 MD5，比對連續回傳值的低 64 bits
  ...
          略過：不需要，已可被預測
  SHA-1 / SHA-256 搜尋：同上，改用 SHA-1 與 SHA-256（完整摘要或截成 8..32 bytes），
          MD5 沒有算中時才執行。
          略過：不需要，已可被預測
  結果 : 不通過。可被預測：java.util.Random。不是來自正確取種子的密碼學安全亂數產生器（CSPRNG）。

原始碼提示（從程式碼找出、供審查者參考；不影響判定結果）
  第 4 行：java.util.Random、Math.random()、ThreadLocalRandom、SplittableRandom
        或 commons-lang 的亂數工具都不是 CSPRNG；TLS BR 7.1.2 要求 64 bits 的 CSPRNG 輸出
        （Bugzilla 2085769：java.util.Random）。

========================================================================================
總結論：不通過。輸出可被預測（附加檢查）：java.util.Random。
        請改用密碼學安全的亂數產生器，例如 java.security.SecureRandom 或 HSM，
        且不要給固定的種子。
        SP 800-22 結果：通過（統計檢定看不出這個問題）
        警語：統計測試只能證明「不隨機（Non-random）」，無法證明「不可預測（Unpredictable）」。
        「通過」不代表亂數產生器在密碼學上安全；附加檢查只抓得到 java.util.Random、ThreadLocalRandom、
        SplittableRandom、種子固定與種子取自時間、以小範圍數字當種子的 SHA1PRNG、對 2^31 以下數字取 MD5／SHA-1／SHA-256，
        以及啟動時讀取時鐘當種子或雜湊輸入。其他可被預測的產生器、只在啟動時取一次種子的 DRBG、
        虛擬機快照還原後狀態重複等問題仍可能通過（見上方原始碼提示）。亂數源請使用 SecureRandom 或 HSM
        （SP 800-90A Rev. 1 8.6.3、8.6.5：種子須來自核可的亂數源，熵至少等於安全強度）。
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
  雜訊源的熵評估屬於 SP 800-90B，本工具不涵蓋（只借用它重新啟動測試的觀念，3.1.4）。

## 檢測依據與方法論

**要求。** Baseline Requirements 對序號只有一句話，寫在 TLS BR 7.1.2 每一種憑證設定檔裡
（S/MIME BR 7.1 相同；Code Signing BR 7.1 文字相同但沒有 2¹⁵⁹ 上限）：

> `serialNumber`: MUST be a non-sequential number greater than zero (0) and less than 2¹⁵⁹ containing at least
> 64 bits of output from a CSPRNG.

TLS BR 1.6.1 對 CSPRNG 的定義只有「A random number generator intended for use in a cryptographic system」。
BR 沒有說要怎麼證明產生器符合這句話，所以本工具的檢測方法依據 NIST：

| 要求的部分 | 工具怎麼檢查 | 依據 |
| --- | --- | --- |
| greater than zero (0) and less than 2¹⁵⁹ | 第 1 部分：每個值都必須在 1 .. 2¹⁵⁹ − 1（受測的不是序號時用 `--no-range-check`） | BR 條文本身 |
| non-sequential | 第 1 部分（會變動的 bit、偏差、相關、碰撞）、SP 800-22（計數器會讓 Frequency、Runs 等檢定不通過）、重新啟動檢查；原始碼提示會指出計數器 | SP 800-22 Rev. 1a 第 2 章 |
| at least 64 bits | 第 1 部分找出會變動的 bit（上限）；對宣稱的 64-bit 欄位執行 SP 800-22，必須通過 | SP 800-22 Rev. 1a 4.2.1、4.2.2（通過比例與 P-value 均勻性） |
| output from a CSPRNG | (a) 輸出要看起來隨機：SP 800-22；(b) 要不可預測：附加檢查辨識非密碼學產生器，並搜尋 CSPRNG 不該有的種子（固定值、時間、hashCode、小範圍數字） | SP 800-22 Rev. 1a 1.1.2（種子必須不可預測，且不能由產生的值推得）、1.1.4（PRNG 的種子要取自 RNG）；SP 800-90A Rev. 1 8.6.3（熵輸入至少等於安全強度）、8.6.5（核可的亂數源）、8.6.7（時間戳只能當 nonce，不能當熵）；SP 800-90B 3.1.4（重新啟動測試：重新啟動後的輸出不得相關） |

SP 800-22 自己也說「statistical testing cannot serve as a substitute for cryptanalysis」（摘要）：以時間當種子的
SHA1PRNG 能通過全部 15 項檢定。這就是附加檢查存在的原因，也是「通過」只能當自我檢查、不能當證明的原因。

NIST 文件放在 `nist/`：

| 檔案 | 文件 | 用途 | NIST 官方頁面 |
| --- | --- | --- | --- |
| [`NIST.SP.800-22r1a.pdf`](nist/NIST.SP.800-22r1a.pdf) | SP 800-22 Rev. 1a，A Statistical Test Suite for Random and Pseudorandom Number Generators（2010） | 第 2 部分；1.1.2、1.1.4 | [csrc.nist.gov](https://csrc.nist.gov/pubs/sp/800/22/r1/upd1/final) |
| [`NIST.SP.800-90Ar1.pdf`](nist/NIST.SP.800-90Ar1.pdf) | SP 800-90A Rev. 1，Deterministic Random Bit Generators（2015） | 報告與原始碼提示引用的取種子規定（8.6） | [csrc.nist.gov](https://csrc.nist.gov/pubs/sp/800/90/a/r1/final) |
| [`NIST.SP.800-90B.pdf`](nist/NIST.SP.800-90B.pdf) | SP 800-90B，Entropy Sources（2018） | 重新啟動與種子熵檢查依據的重新啟動測試（3.1.4） | [csrc.nist.gov](https://csrc.nist.gov/pubs/sp/800/90/b/final) |
| [`NIST.SP.800-90C.pdf`](nist/NIST.SP.800-90C.pdf) | SP 800-90C，RBG Constructions（2025） | 背景：DRBG 如何建立在熵源之上 | [csrc.nist.gov](https://csrc.nist.gov/pubs/sp/800/90/c/final) |

`nist/` 內是工具依據的版本；各文件的最新狀態請見 NIST 官方頁面。

SP 800-90A Rev. 2 目前是 pre-draft（2025-09-04 徵求意見），還沒有可依循的條文。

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
| 值域 | 值為 0，或大於等於 2¹⁵⁹（TLS BR 7.1.2）；可用 `--no-range-check` 關閉 |

### 附加檢查：可被預測的產生器（不屬於 SP 800-22）

下列產生器都能通過 SP 800-22，但可被預測。任一項檢查發現問題，總結論就是不通過，不論 SP 800-22 結果如何。

| 檢查 | 抓得到什麼 | 作法 |
| --- | --- | --- |
| 重新啟動 | **任何**產生器的固定種子：`SHA1PRNG` 在第一次取值前 `setSeed(固定值)`、Bouncy Castle `DigestRandomGenerator`／SP 800-90A DRBG 用固定種子、`FixedSecureRandom`、`new Random(42)`；也包括從固定值開始的計數器，以及以秒為單位的時間 | 把 `.java` 從頭載入兩次（新的 class loader，static 欄位重新初始化），等同程式啟動兩次；兩次的前 1,000 個值必須不同 |
| 種子熵 | **任何**產生器的種子取自範圍小的來源，例如 `setSeed(System.currentTimeMillis())` | 連續從頭啟動 300 次，各取第一個值；同一毫秒內的啟動會產生相同的值，正確的產生器只會偶然重複 |
| `java.util.Random` | `nextBytes`、`nextInt`、`nextLong` | 只有 48-bit 狀態，每個 32-bit 輸出洩漏其中 32 bits；對每一對相鄰的 32-bit 片段試遍剩下的 2^16 種狀態（偶然算中機率 1/65,536） |
| `SplittableRandom` | `nextLong`、`nextBytes` | 輸出 = mix(種子)，種子每次加 gamma；反推 64-bit 混合函數，相鄰種子差值固定即可預測 |
| `ThreadLocalRandom` | `nextLong`、`nextInt`、`nextBytes` | 同上；32-bit 輸出（`nextInt`、`nextBytes`）缺的 32 bits 用搜尋補齊（2^32 種候選，約數秒） |
| 時鐘種子搜尋 | 種子或雜湊輸入取自受測程式啟動時的時鐘，只要是工具能重算的形式：`setSeed(System.nanoTime())`、`setSeed(currentTimeMillis())`、時間文字（`yyyyMMddHHmmss[SSS]`，本地時間或 UTC）、`SHA-256(nanoTime)` 等。BJCA 與 SECOM 用「由啟動時間推得的值」當 SHA1PRNG 種子（[2096163](https://bugzilla.mozilla.org/show_bug.cgi?id=2096163)、[2096366](https://bugzilla.mozilla.org/show_bug.cgi?id=2096366)） | 每次啟動都由工具自己執行，啟動前與取得第一個值後各讀一次 `currentTimeMillis()` 與 `nanoTime()`；這段期間內的每個讀數（毫秒、秒、微秒、奈秒）寫成數字（8 bytes，兩種位元組順序）、十進位文字或日期文字，分別當 `SHA1PRNG` 種子或 MD5／SHA-1／SHA-256 的輸入，比對方式同 SHA1PRNG 種子搜尋；取時間範圍最窄的 8 次啟動，有 2 次可算出即不通過 |
| SHA1PRNG 種子搜尋 | `SHA1PRNG` 第一次取值前以一個數字當全部種子，例如 2016 年前的 EJBCA：`setSeed(Math.abs(時間 + this.hashCode()))`（[Bugzilla 2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752)）；hashCode 讓每次啟動都不同，種子熵檢查抓不到 | 試遍 [開始時間 − 60 秒, 結束時間 + 2^31) 與 2^24 以下的每個種子，把第一個輸出（原樣、最高位元清除、有號數取 `abs()`、或前面有前綴）與 300 次啟動的第一個值比對；有 2 次啟動可由種子算出即不通過 |
| MD5 搜尋 | 對 2^31 以下數字的十進位文字取 MD5，例如 SHECA 的計數器（[Bugzilla 2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752)）或 31-bit 亂數（[2090881](https://bugzilla.mozilla.org/show_bug.cgi?id=2090881)） | 算出全部 2^31 個摘要，比對連續回傳值的低 64 bits（摘要第 8..15 byte，摘要截成 8 bytes 時為第 0..7 byte）；有 2 個值可由數字算出即不通過，報告會註明數字是否為計數器 |
| SHA-1／SHA-256 搜尋 | 同上，但改用 SHA-1 或 SHA-256，例如 `SHA-256(計數器)` 取前 16 bytes：輸出看起來完全隨機、不會重複，其他檢查都抓不到 | MD5 沒有算中時，對同樣 2^31 個數字取 SHA-1 與 SHA-256，比對完整摘要的最後 8 bytes，以及摘要截成 8、16、20、24、32 bytes 時的最後 8 bytes；判定方式同 MD5 搜尋 |

這些搜尋使用全部處理器；只在其他檢查都沒發現問題時才執行（也就是正確的產生器每次都會跑完全部搜尋）。時鐘種子搜尋約數秒，其餘搜尋 16 執行緒實測合計約 3.5 分鐘；可用 `--no-seed-search` 全部關閉。

工具取連續 1,000 個回傳值，依各產生器的輸出順序、從每個 byte 位置起切成 32/64-bit 片段，
所以亂數部分不必對齊（例如前面還有一個 byte 的前綴）；某種切法有一半以上的相鄰片段被算中，就判定可被預測。

不涵蓋：
- `Math.random()`、`SplittableRandom.nextInt`
- JDK 17 起的 `RandomGenerator` 演算法（`L64X128MixRandom`、`Xoshiro256PlusPlus` 等）
- 種子可猜、每次啟動都不同，但既不是搜尋範圍內的 `SHA1PRNG` 種子，也不是上述形式的時鐘讀數，例如時間混入 process id，或以時間當種子的其他 DRBG（Bouncy Castle、給了種子的 JDK `DRBG`）
- 在建立產生器之前很久就取得、且每次啟動都不同的種子（例如存在檔案裡的時間戳）；每個程序只取一次的種子（例如 JVM 啟動時間）會被重新啟動檢查抓到
- DRBG 只取一次高熵種子，但被 VM 快照重複或從不重新取種子（Bugzilla 2085752 對 `BCSP800Hybrid` 的質疑、[2097438](https://bugzilla.mozilla.org/show_bug.cgi?id=2097438)）：從輸出看不出來；原始碼提示會指出這類程式
- 對 2^31 以上的數字、二進位（而非十進位文字）的數字、或加了前後綴的文字取雜湊；MD5、SHA-1、SHA-256 以外的雜湊函數
- 計數器或時間只佔欄位的一部分時，第 1 部分仍會把它算成「會變動的 bit」（報告標示為上限），要靠 SP 800-22 判定；
  實測最後一個 byte 為計數器的 8-byte 值會被 SP 800-22 判定不通過（`test_counter_byte.java`），但無法保證所有排列方式都抓得到

### 原始碼提示

檢查結束後，報告會列出 `.java` 檔中曾造成 CA 事故、或任何輸出檢定都看不到的寫法，附行號、Bugzilla 事故與 SP 800-90A 條文：
`setSeed()` 用了時間、hashCode 或 process id；任何 `setSeed()`；`java.util.Random` 等非密碼學產生器；應用程式自己建立的 DRBG
（`BCSP800Hybrid`、`SP800SecureRandomBuilder` 等）；雜湊；值裡有時間；`abs()` 與有號的 `new BigInteger(bytes)`；計數器；取餘數；
短於 8 bytes 的 byte 陣列。這些只是給審查者的提示，不影響判定結果；正確的產生器用到其中的寫法（例如 64 bits 亂數前面加日期前綴）
仍只依各項檢查判定。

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
`test_secure_random.java` 與 `test_ok_*.java` 是正確寫法，工具會判定通過（用來確認不會誤判）；其餘工具都會判定不通過。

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
| `test_counter_byte.java` | `SecureRandom` 取 8 bytes，最後一個 byte 改成計數器 | 只有 56 bits，但每個 bit 都會變動且看起來平衡 | SP 800-22（BlockFrequency、FFT） |
| `test_sha256_counter.java` | 對計數器的十進位文字取 SHA-256，取前 16 bytes | 可由計數器算出，輸出看起來完全隨機 | 附加檢查：SHA-1／SHA-256 搜尋 |
| `test_ok_ejbca_159bit.java` | `new BigInteger(159, SecureRandom)`，20 octets | 無（正確寫法） | 通過 |
| `test_ok_drbg.java` | JDK 的 SP 800-90A DRBG（`SecureRandom.getInstance("DRBG")`）取 8 bytes | 無（正確寫法） | 通過 |
| `test_ok_date_prefix_64bit.java` | `0x40` + 日期（YYYYMMDD）+ 8 bytes `SecureRandom` | 無（有固定格式的前綴沒關係，後面有完整 64 bits 亂數即可） | 通過 |
| `test_ok_uuid.java` | UUID v4（122 bits 亂數，6 個固定 bit） | 無（正確寫法） | 通過 |

取自 Bugzilla 憑證序號事故的 case：

| 檔案 | 事故 | 產生方式 | 由哪一項抓到 |
| --- | --- | --- | --- |
| `test_md5_31bit.java` | [2090881](https://bugzilla.mozilla.org/show_bug.cgi?id=2090881) SHECA | 對 31-bit 亂數整數取 MD5，再改第一個 byte | 第 1 部分（碰撞）與附加檢查：MD5 搜尋 |
| `test_md5_counter.java` | [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) SHECA | 對計數器的十進位文字取 MD5，再改第一個 byte | 附加檢查：MD5 搜尋 |
| `test_sha1prng_time_seed.java` | [2096163](https://bugzilla.mozilla.org/show_bug.cgi?id=2096163) BJCA | `SHA1PRNG` 用熵不足的種子（這裡用時間）初始化 | 附加檢查：種子熵（同一毫秒內的啟動會重複）；啟動較慢、沒有重複時由時鐘種子搜尋抓到 |
| `test_sha1prng_time_hash_seed.java` | [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) BJCA、GDCA、SECOM、SSL.com、TunTrust 等；[2096692](https://bugzilla.mozilla.org/show_bug.cgi?id=2096692) SSL.com、[2097438](https://bugzilla.mozilla.org/show_bug.cgi?id=2097438) TunTrust | 2016 年前的 EJBCA：`SHA1PRNG` 先 `setSeed(Math.abs(時間 + this.hashCode()))`，16 octets，`abs()` 寫法 | 附加檢查：SHA1PRNG 種子搜尋 |
| `test_java_random_biginteger.java` | [2085769](https://bugzilla.mozilla.org/show_bug.cgi?id=2085769) Certigna | 同一個 `java.util.Random`：第一個 byte `1 + nextInt(127)`，其餘 `new BigInteger(152, random)` | 附加檢查：`java.util.Random`（自第 1 byte） |
| `test_snowflake_random.java` | [2090925](https://bugzilla.mozilla.org/show_bug.cgi?id=2090925) CFCA | 固定前綴 + Snowflake ID（時間、機器、序號）+ 52 bits `SecureRandom` | 第 1 部分（bit 偏差、相關）與 SP 800-22 |
| `test_secure_random_abs.java` | [2087918](https://bugzilla.mozilla.org/show_bug.cgi?id=2087918) TWCA | 64-bit `SecureRandom` 值被當成有號整數再取 `abs()`：bit 63 永遠是 0，只剩 63 bits | SP 800-22 |
| `test_date_counter_24bit.java` | [2087236](https://bugzilla.mozilla.org/show_bug.cgi?id=2087236) TWCA | `0x40` + 日期（YYYYMMDD）+ 補零 + 16-bit 計數器 + 24 bits `SecureRandom` | 第 1 部分（只有 40 個 bit 在變、bit 偏差與相關）與 SP 800-22 |
| `test_sequential_40bit.java` | [2087990](https://bugzilla.mozilla.org/show_bug.cgi?id=2087990) SECOM | 32-bit 流水號 + 40 bits `SecureRandom` | 第 1 部分（只有 56 bits 亂數、bit 偏差）與 SP 800-22 |
| `test_sha1prng_time_hash_seed_8octets.java` | [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) 2016 年前的 EJBCA | 同上一列的 EJBCA 種子，8 octets、無號原樣輸出 | 附加檢查：SHA1PRNG 種子搜尋 |
| `test_counter_27bit.java` | [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) I.CA；D-Trust 的 20-bit 序號（[2097595](https://bugzilla.mozilla.org/show_bug.cgi?id=2097595)）屬同一類 | 從 100,000,000 開始的計數器（27 bits） | 第 1 部分與附加檢查：重新啟動 |
| `test_increment_128bit.java` | [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) Certum | 一個 128-bit 亂數，之後每張加 1 | 第 1 部分（只有低位在變）與 SP 800-22 |
| `test_sha1prng_time_hash_seed_top.java` | [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) 留言 4、[2096163](https://bugzilla.mozilla.org/show_bug.cgi?id=2096163) BJCA、[2087677](https://bugzilla.mozilla.org/show_bug.cgi?id=2087677) GDCA、[2096366](https://bugzilla.mozilla.org/show_bug.cgi?id=2096366) SECOM | EJBCA 的時間 + hashCode 種子，配上 EJBCA 2019 年後的序號寫法 `new BigInteger(127, random)`（最高位元清除） | 附加檢查：SHA1PRNG 種子搜尋 |
| `test_sha1prng_nanotime_seed.java` | [2096163](https://bugzilla.mozilla.org/show_bug.cgi?id=2096163) BJCA、[2096366](https://bugzilla.mozilla.org/show_bug.cgi?id=2096366) SECOM（種子由啟動時間推得，報告未說明確切方式） | `SHA1PRNG` 先 `setSeed(System.nanoTime())` | 附加檢查：時鐘種子搜尋 |
| `test_sha1prng_time_text_seed.java` | 同上 | `SHA1PRNG` 以啟動時間的文字 `yyyyMMddHHmmssSSS` 當種子 | 附加檢查：種子熵（文字只到毫秒，同一毫秒內的啟動會重複）；沒有重複時由時鐘種子搜尋抓到 |
| `test_sha1prng_jvm_start_seed.java` | 同上 | `SHA1PRNG` 以 Java 程序的啟動時間當種子 | 附加檢查：重新啟動 |
| `test_sha256_nanotime.java` | [2090881](https://bugzilla.mozilla.org/show_bug.cgi?id=2090881) SHECA（雜湊不會增加熵） | 對 `System.nanoTime()` 的文字取 `SHA-256`，取前 16 bytes | 附加檢查：時鐘種子搜尋 |

以 Bugzilla 事故為主的對照（根本原因依各事故報告；未公開的部分照實註明）：

| 事故 | CA | 根本原因 | 對應案例 | 由哪一項抓到 |
| --- | --- | --- | --- | --- |
| [2085752](https://bugzilla.mozilla.org/show_bug.cgi?id=2085752) | 多家（研究者總整理） | 2016 年前 EJBCA 的 SHA1PRNG 以「時間 + hashCode」當種子（`abs()` 與 2019 年後 top 兩種寫法）；SHECA 對計數器取 MD5；I.CA、D-TRUST、LAWtrust、Halcom 的短計數器；Certum 逐張加 1；SECOM 固定前綴；CFCA 時間欄位；TWCA 日期加計數器 | `test_sha1prng_time_hash_seed`、`_8octets`、`_top`、`test_md5_counter`、`test_counter_27bit`、`test_increment_128bit` | SHA1PRNG 種子搜尋、MD5 搜尋、第 1 部分、重新啟動、SP 800-22 |
| [2096163](https://bugzilla.mozilla.org/show_bug.cgi?id=2096163) | BJCA | `SHA1PRNG` 被明確以熵不足的種子初始化，序號 16 bytes 全取自它；種子來源未公開 | `test_sha1prng_time_seed`、`test_sha1prng_time_hash_seed_top`、`test_sha1prng_nanotime_seed`、`test_sha1prng_time_text_seed`、`test_sha1prng_jvm_start_seed` | 種子熵、SHA1PRNG 種子搜尋、時鐘種子搜尋、重新啟動 |
| [2096366](https://bugzilla.mozilla.org/show_bug.cgi?id=2096366) | SECOM | `SHA1PRNG` 以「CA 系統啟動時間推得的值」當種子，序號 16 bytes；確切公式未公開 | 同上 | 同上 |
| [2087677](https://bugzilla.mozilla.org/show_bug.cgi?id=2087677) | GDCA | 客製化 EJBCA Community Edition，`SHA1PRNG` 的種子輸入含時間戳，2017 年起 16 octets；確切公式未公開 | `test_sha1prng_time_hash_seed_top` | SHA1PRNG 種子搜尋 |
| [2096692](https://bugzilla.mozilla.org/show_bug.cgi?id=2096692) | SSL.com | EJBCA 6.6.0 之前：每次啟動以「毫秒時間 + 31-bit hashCode」當種子，最多約 31 bits 熵 | `test_sha1prng_time_hash_seed` | SHA1PRNG 種子搜尋 |
| [2097438](https://bugzilla.mozilla.org/show_bug.cgi?id=2097438) | TunTrust | 應用程式層的 `SHA1PRNG`，無法證明初始化時的熵（2085752 顯示為 20 octets、`abs()` 寫法）；目前改用 `BCSP800Hybrid` | `test_sha1prng_time_hash_seed` | SHA1PRNG 種子搜尋；`BCSP800Hybrid` 只取一次種子屬從輸出看不出的問題，由原始碼提示指出 |
| [2090881](https://bugzilla.mozilla.org/show_bug.cgi?id=2090881) | SHECA | .NET `System.Random` 取 31-bit 整數，對十進位文字取 MD5，第一個 byte 改成 `(b & 0x7F) \| 0x40` | `test_md5_31bit` | 第 1 部分（碰撞）與 MD5 搜尋 |
| [2097595](https://bugzilla.mozilla.org/show_bug.cgi?id=2097595) | D-Trust | 2016 年的 CA 憑證序號只有 3 octets（20 bits），在計數器上；產生方式仍在調查 | `test_counter_27bit`（同類） | 第 1 部分與重新啟動 |
| [2087236](https://bugzilla.mozilla.org/show_bug.cgi?id=2087236) | TWCA | CA 憑證：`0x40` + 日期 + 補零 + 16-bit 計數器 + 24 bits 亂數；用戶憑證：64-bit 值當有號數取 `abs()`，只剩 63 bits（併入 [2087918](https://bugzilla.mozilla.org/show_bug.cgi?id=2087918)） | `test_date_counter_24bit`、`test_secure_random_abs` | 第 1 部分與 SP 800-22；SP 800-22 |
| [2087990](https://bugzilla.mozilla.org/show_bug.cgi?id=2087990) | SECOM | 32-bit 流水號 + 40 bits CSPRNG 輸出 | `test_sequential_40bit` | 第 1 部分與 SP 800-22 |
| [2085769](https://bugzilla.mozilla.org/show_bug.cgi?id=2085769) | Certigna | `java.util.Random` | `test_java_random_biginteger` | 附加檢查：`java.util.Random` |
| [2090925](https://bugzilla.mozilla.org/show_bug.cgi?id=2090925) | CFCA | 時間欄位與 BCD 數字，亂數不足 64 bits | `test_snowflake_random` | 第 1 部分與 SP 800-22 |

[2093236](https://bugzilla.mozilla.org/show_bug.cgi?id=2093236)（BJCA，OCSP responder 拒絕 32 bytes 的 nonce）是 OCSP 請求處理的問題，
與產生亂數無關，所以沒有對應的 case。

可被預測的產生器（`java.util.Random`、`ThreadLocalRandom`、`SplittableRandom`、種子固定或取自時間）與 MD5、SHA-256 那幾例
都能通過 SP 800-22：單靠統計檢定看不出這些問題。

`demo` 指令會用幾種故意寫錯的 64-bit 產生方式示範結構分析與附加檢查：
- 只取 4 bytes、排除 0x00、重複 bytes
- `new BigInteger(bytes).abs()`、對 10^18 取餘數
- `java.util.Random`、`ThreadLocalRandom`、`SplittableRandom` 的 `nextBytes`／`nextLong`
- 固定種子的 `SHA1PRNG`
- 對 31-bit 整數取 MD5（同 Bugzilla 2090881）

## 限制

- **檢測的是原始碼，不是已簽發的憑證。** 工具呼叫 `genRandom()` 產生新的值來分析，不能讀入憑證或序號清單
  回頭判斷（`file` 指令只做 SP 800-22，看不出種子太弱這類問題）。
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
- 種子熵與時鐘種子檢查需要在同一個程序內快速、重複地啟動；初始化很慢的產生器（例如要登入 HSM，
  每次啟動超過 8 ms）不會做時鐘種子搜尋。
- SP 800-22 是統計檢定套件；熵評估（SP 800-90B）不在本工具範圍。

## 問題回報

發現 bug 或其他問題，請[建立 issue](https://github.com/TWCA-official/random_test/issues)。
特別是：某種可被預測、或亂數 bits 不足的產生方式卻被判定通過，且不在[限制](#限制)已列出的情況中，
請附上 `.java` 檔與報告一併回報。

本 repo 不受理憑證問題回報（Certificate Problem Report）。疑似金鑰洩漏或憑證誤發，請依 TWCA 適用之
CP/CPS 第 1.5.2 節與第 4.9.3 節，聯絡 ca@twca.com.tw。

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

`nist/` 內的檔案是 NIST 的出版品，僅供參考，不在本授權範圍內。
