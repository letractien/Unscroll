// Pinyin for the beginner track, spaced by syllable for the tone exercises.
// Use the Taiwan MOE Concised Mandarin Chinese Dictionary for modern readings.

const SYLLABLES = {
  "光": "guāng", "冰": "bīng", "刷": "shuā", "卡": "kǎ", "另": "lìng", "外": "wài", "帶": "dài", "山": "shān",
  "價": "jià", "原": "yuán", "才": "cái", "改": "gǎi", "方": "fāng", "正": "zhèng", "短": "duǎn",
  "秤": "chèng", "約": "yuē", "線": "xiàn", "重": "zhòng",
  "優": "yōu", "合": "hé", "孩": "hái", "惠": "huì", "步": "bù", "珍": "zhēn", "珠": "zhū",
  "節": "jié", "綠": "lǜ", "舒": "shū", "跑": "pǎo", "適": "shì",
  "週": "zhōu", "鞋": "xié", "其": "qí", "實": "shí", "冷": "lěng", "拍": "pāi", "己": "jǐ",
  "一": "yī", "七": "qī", "三": "sān", "上": "shàng", "下": "xià", "不": "bù", "中": "zhōng", "久": "jiǔ", "九": "jiǔ",
  "也": "yě", "了": "le", "二": "èr", "五": "wǔ", "些": "xiē", "人": "rén", "什": "shén", "今": "jīn", "他": "tā",
  "件": "jiàn", "位": "wèi", "你": "nǐ", "來": "lái", "個": "gè", "們": "men", "做": "zuò", "兩": "liǎng", "八": "bā",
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
  "便": "pián", "元": "yuán", "共": "gòng", "出": "chū", "分": "fēn", "刻": "kè", "半": "bàn", "只": "zhǐ", "呀": "ya", "哎": "āi", "商": "shāng", "塊": "kuài", "失": "shī", "始": "shǐ", "宜": "yí", "專": "zhuān", "差": "chā", "已": "yǐ", "平": "píng", "店": "diàn", "拜": "bài", "整": "zhěng", "斤": "jīn", "最": "zuì", "望": "wàng", "林": "lín", "果": "guǒ", "次": "cì", "毛": "máo", "法": "fǎ", "洗": "xǐ", "海": "hǎi", "漱": "shù", "澡": "zǎo", "瓜": "guā", "用": "yòng", "碗": "wǎn", "秒": "miǎo", "等": "děng", "算": "suàn", "紀": "jì", "累": "lèi", "經": "jīng", "總": "zǒng", "肉": "ròu", "蕉": "jiāo", "蘋": "píng", "角": "jiǎo", "趣": "qù", "輕": "qīng", "輛": "liàng", "辦": "bàn", "近": "jìn", "陪": "péi", "需": "xū", "顆": "kē", "養": "yǎng", "香": "xiāng",
  "交": "jiāo", "京": "jīng", "介": "jiè", "候": "hòu", "借": "jiè", "公": "gōng", "北": "běi", "司": "sī", "周": "zhōu", "呼": "hū", "咖": "kā", "唱": "chàng", "啡": "fēi", "喂": "wèi", "回": "huí", "姓": "xìng", "寫": "xiě", "市": "shì", "廳": "tīng", "影": "yǐng", "或": "huò", "戲": "xì", "托": "tuō", "接": "jiē", "搭": "dā", "摩": "mó", "旅": "lǚ", "昨": "zuó", "末": "mò", "杯": "bēi", "業": "yè", "樂": "yuè", "機": "jī", "歌": "gē", "水": "shuǐ", "汽": "qì", "然": "rán", "片": "piàn", "玩": "wán", "班": "bān", "現": "xiàn", "睡": "shuì", "禮": "lǐ", "稱": "chēng", "紹": "shào", "習": "xí", "者": "zhě", "聊": "liáo", "聲": "shēng", "聽": "tīng", "自": "zì", "舞": "wǔ", "花": "huā", "茶": "chá", "菜": "cài", "行": "xíng", "貴": "guì", "賣": "mài", "走": "zǒu", "超": "chāo", "跟": "gēn", "跳": "tiào", "送": "sòng", "遊": "yóu", "運": "yùn", "遠": "yuǎn", "部": "bù", "酒": "jiǔ", "錢": "qián", "門": "mén", "闆": "bǎn", "陳": "chén", "雖": "suī", "雨": "yǔ", "音": "yīn", "餐": "cān", "首": "shǒu", "騎": "qí",
  "亮": "liàng", "但": "dàn", "兒": "ér", "午": "wǔ", "厲": "lì", "去": "qù", "叔": "shū", "口": "kǒu", "句": "jù", "叫": "jiào", "吃": "chī", "喝": "hē", "奶": "nǎi", "姨": "yí", "它": "tā", "害": "hài", "容": "róng", "察": "chá", "形": "xíng", "忙": "máng", "思": "sī", "意": "yì", "愛": "ài", "戶": "hù", "房": "fáng", "所": "suǒ", "早": "zǎo", "易": "yì", "會": "huì", "櫃": "guì", "漂": "piào", "漢": "hàn", "真": "zhēn", "眼": "yǎn", "睛": "jīng", "空": "kōng", "穿": "chuān", "窗": "chuāng", "紅": "hóng", "繁": "fán", "聰": "cōng", "腦": "nǎo", "舊": "jiù", "色": "sè", "蘭": "lán", "覺": "jué", "認": "rèn", "語": "yǔ", "調": "tiáo", "謂": "wèi", "識": "shì", "警": "jǐng", "讀": "dú", "買": "mǎi", "長": "cháng", "開": "kāi", "間": "jiān", "難": "nán", "非": "fēi", "飯": "fàn", "體": "tǐ", "髮": "fǎ", "點": "diǎn", "鼻": "bí",
};

const REDUPLICATED = new Set(["哥", "姐", "妹", "弟", "爸", "媽", "奶", "謝", "太"]);
const WORD_READINGS = {
  不好意思: ["bù", "hǎo", "yì", "si"],
  叔叔: ["shú", "shu"],
  有空: ["yǒu", "kòng"],
  沒空: ["méi", "kòng"],
  方便: ["fāng", "biàn"],
  哎呀: ["āi", "yā"],
  家裡: ["jiā", "li"],
  教師: ["jiào", "shī"],
  愛好: ["ài", "hào"],
  這兒: ["zhèr", ""],
  東西: ["dōng", "xi"],
  名字: ["míng", "zi"],
  可樂: ["kě", "lè"],
  和平路: ["hé", "píng", "lù"],
  長什麼樣子: ["zhǎng", "shén", "me", "yàng", "zi"],
};
const PROPER_NAMES = [
  "越南", "中國", "臺灣", "美國", "英國", "河內", "日本", "北京", "上海",
  "大衛", "瑪麗", "小安", "小明", "小麗", "小蘭", "小王", "小花", "小美", "阿南", "阿明", "和平路",
  "王先生", "王老師", "王太太", "王小姐", "王護士", "王醫生", "阮先生", "阮老師", "阮太太", "阮同學", "林先生", "陳老師", "文日",
];
const FULL_NAMES = ["王小明", "王小美", "阮小明", "阮文日", "阮明越"];
const DIGITS = new Set("零一二三四五六七八九");
const HAN = /\p{Script=Han}/u;

const stripTone = (s) => s.normalize("NFD").replace(/[̀́̄̌]/g, "").normalize("NFC");
const toneOf = (s) => {
  const mark = s.normalize("NFD").match(/[̀́̄̌]/)?.[0];
  return mark ? { "̄": 1, "́": 2, "̌": 3, "̀": 4 }[mark] : 5;
};
const PUNCTUATION = { "，": ",", "。": ".", "？": "?", "！": "!", "、": "," };

export function pinyin(sentence, { sentenceCase = true, toneSandhi = true } = {}) {
  const chars = [...sentence];
  const capitalized = new Set();
  for (const name of [...PROPER_NAMES, ...FULL_NAMES]) {
    for (let at = sentence.indexOf(name); at >= 0; at = sentence.indexOf(name, at + name.length)) {
      const index = [...sentence.slice(0, at)].length;
      capitalized.add(index);
      if (FULL_NAMES.includes(name)) capitalized.add(index + 1);
    }
  }
  if (!sentenceCase && "王阮林陳".includes(sentence) && chars.length === 1) capitalized.add(0);
  const base = chars.map((ch, i) => {
    if (!HAN.test(ch)) return null;
    const syllable = SYLLABLES[ch];
    if (!syllable) throw new Error(`No pinyin for '${ch}' in ${sentence}`);
    if (ch === "覺" && chars[i - 1] === "睡") return "jiào";
    if (ch === "樂" && chars[i - 1] === "快") return "lè";
    if (ch === "得" && chars[i + 1] === "到") return "dé";
    if (i > 0 && chars[i - 1] === ch && REDUPLICATED.has(ch)) return stripTone(syllable);
    return syllable;
  });
  for (const [word, reading] of Object.entries(WORD_READINGS)) {
    for (let i = 0; i <= chars.length - word.length; i++) {
      if (chars.slice(i, i + word.length).join("") !== word) continue;
      reading.forEach((syllable, offset) => { base[i + offset] = syllable; });
    }
  }
  const out = [];
  let capital = sentenceCase;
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
    if (!syllable) return;
    const next = chars[i + 1] && HAN.test(chars[i + 1]) ? chars[i + 1] : null;
    if (toneSandhi && ch === "不") syllable = next && toneOf(base[i + 1]) === 4 ? "bú" : "bù";
    if (toneSandhi && ch === "一") {
      const keeps = !next || DIGITS.has(next) || (i > 0 && "第十百千萬之期拜週月".includes(chars[i - 1]));
      if (!keeps) syllable = [4, 5].includes(toneOf(base[i + 1])) ? "yí" : "yì";
    }
    if (capital || capitalized.has(i)) {
      syllable = syllable[0].toUpperCase() + syllable.slice(1);
      capital = false;
    }
    out.push(syllable);
  });
  return out.join(" ");
}
