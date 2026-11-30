// Pinyin for the closed set of characters of the beginner track, laid out one syllable per Han character
// (docs/LEARNING_CONTENT.md section 2). A character missing here stops the generator: add it with its Taiwan reading.

const SYLLABLES = {
  "一": "yī", "七": "qī", "三": "sān", "上": "shàng", "下": "xià", "不": "bù", "中": "zhōng", "久": "jiǔ", "九": "jiǔ",
  "也": "yě", "了": "le", "二": "èr", "五": "wǔ", "些": "xiē", "人": "rén", "什": "shén", "今": "jīn", "他": "tā",
  "件": "jiàn", "位": "wèi", "你": "nǐ", "來": "lái", "個": "ge", "們": "men", "做": "zuò", "兩": "liǎng", "八": "bā",
  "六": "liù", "再": "zài", "別": "bié", "到": "dào", "刀": "dāo", "動": "dòng", "護": "hù", "請": "qǐng", "歡": "huān",
  "迎": "yíng", "新": "xīn", "十": "shí", "千": "qiān", "南": "nán", "友": "yǒu", "哥": "gē", "哪": "nǎ", "喜": "xǐ",
  "嗎": "ma", "四": "sì", "因": "yīn", "國": "guó", "在": "zài", "多": "duō", "大": "dà", "天": "tiān", "太": "tài",
  "她": "tā", "好": "hǎo", "妹": "mèi", "姐": "jiě", "媽": "mā", "子": "zi", "字": "zì", "學": "xué", "安": "ān",
  "完": "wán", "客": "kè", "家": "jiā", "對": "duì", "小": "xiǎo", "少": "shǎo", "就": "jiù", "工": "gōng",
  "師": "shī", "常": "cháng", "年": "nián", "幫": "bāng", "幾": "jǐ", "弟": "dì", "張": "zhāng", "很": "hěn",
  "後": "hòu", "得": "de", "心": "xīn", "怎": "zěn", "想": "xiǎng", "我": "wǒ", "打": "dǎ", "手": "shǒu",
  "把": "bǎ", "支": "zhī", "教": "jiāo", "文": "wén", "日": "rì", "明": "míng", "是": "shì",
  "時": "shí", "晚": "wǎn", "月": "yuè", "有": "yǒu", "服": "fú", "本": "běn", "李": "lǐ", "東": "dōng",
  "校": "xiào", "桌": "zhuō", "條": "tiáo", "椅": "yǐ", "樣": "yàng", "歲": "suì", "每": "měi", "氣": "qì",
  "沒": "méi", "河": "hé", "灣": "wān", "為": "wèi", "無": "wú", "照": "zhào", "爸": "bà", "物": "wù",
  "牛": "niú", "狗": "gǒu", "王": "wáng", "瑪": "mǎ", "生": "shēng", "男": "nán", "百": "bǎi", "的": "de",
  "看": "kàn", "瑞": "ruì", "碼": "mǎ", "程": "chéng", "第": "dì", "筆": "bǐ", "紙": "zhǐ", "給": "gěi",
  "美": "měi", "羊": "yáng", "老": "lǎo", "臺": "tái", "興": "xìng", "衛": "wèi", "英": "yīng", "號": "hào",
  "蛇": "shé", "衣": "yī", "西": "xī", "要": "yào", "見": "jiàn", "視": "shì", "話": "huà", "詞": "cí", "辭": "cí",
  "課": "kè", "誰": "shéi", "謝": "xiè", "豬": "zhū", "貓": "māo", "起": "qǐ", "越": "yuè", "車": "chē",
  "這": "zhè", "過": "guò", "那": "nà", "邊": "biān", "醫": "yī", "院": "yuàn", "還": "hái", "士": "shì", "作": "zuò", "女": "nǚ",
  "阮": "ruǎn", "雙": "shuāng", "隻": "zhī", "雞": "jī", "零": "líng", "電": "diàn", "遲": "chí", "高": "gāo",
  "鴨": "yā", "麗": "lì", "麼": "me", "典": "diǎn", "報": "bào", "書": "shū", "內": "nèi", "頭": "tóu",
  "先": "xiān", "可": "kě", "以": "yǐ", "名": "míng", "問": "wèn", "題": "tí", "拿": "ná", "何": "hé",
  "同": "tóng", "關": "guān", "係": "xì", "呢": "ne", "吧": "ba", "啊": "a", 
  "都": "dōu", "加": "jiā", "您": "nín", "而": "ér", "知": "zhī", "道": "dào", "阿": "ā", "前": "qián", "面": "miàn", "路": "lù", "床": "chuáng", "事": "shì", "情": "qíng", "星": "xīng", "期": "qí", "說": "shuō", "萬": "wàn", "億": "yì", "找": "zhǎo", "裡": "lǐ",   "朋": "péng", "和": "hàn", "坐": "zuò", "魚": "yú",
};

const REDUPLICATED = new Set(["哥", "姐", "妹", "弟", "爸", "媽", "謝", "太"]);
const NEUTRAL_SECOND = { "東西": 1, "名字": 1 };
const DIGITS = new Set("零一二三四五六七八九");
const HAN = /\p{Script=Han}/u;

const stripTone = (s) => s.normalize("NFD").replace(/[̀́̄̌]/g, "").normalize("NFC");
const toneOf = (s) => {
  const mark = s.normalize("NFD").match(/[̀́̄̌]/)?.[0];
  return mark ? { "̄": 1, "́": 2, "̌": 3, "̀": 4 }[mark] : 5;
};
const PUNCTUATION = { "，": ",", "。": ".", "？": "?", "！": "!", "、": "," };

export function pinyin(sentence) {
  const chars = [...sentence];
  const base = chars.map((ch, i) => {
    if (!HAN.test(ch)) return null;
    const syllable = SYLLABLES[ch];
    if (!syllable) throw new Error(`No pinyin for '${ch}' in ${sentence}`);
    if (i > 0 && chars[i - 1] === ch && REDUPLICATED.has(ch)) return stripTone(syllable);
    if (i > 0 && NEUTRAL_SECOND[chars[i - 1] + ch]) return stripTone(syllable);
    return syllable;
  });
  const out = [];
  let capital = true;
  chars.forEach((ch, i) => {
    if (!HAN.test(ch)) {
      const mark = PUNCTUATION[ch];
      if (mark && out.length) {
        out[out.length - 1] += mark;
        if (".?!".includes(mark)) capital = true;
      }
      return;
    }
    let syllable = base[i];
    const next = chars[i + 1] && HAN.test(chars[i + 1]) ? chars[i + 1] : null;
    if (ch === "不") syllable = next && toneOf(base[i + 1]) === 4 ? "bú" : "bù";
    if (ch === "一") {
      const keeps = !next || DIGITS.has(next) || (i > 0 && "第十百千萬之期月".includes(chars[i - 1]));
      if (!keeps) syllable = [4, 5].includes(toneOf(base[i + 1])) ? "yí" : "yì";
    }
    if (capital) {
      syllable = syllable[0].toUpperCase() + syllable.slice(1);
      capital = false;
    }
    out.push(syllable);
  });
  return out.join(" ");
}
