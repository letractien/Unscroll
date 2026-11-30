import { mkdirSync, readdirSync, unlinkSync, writeFileSync } from "node:fs";
import { join } from "node:path";

const root = process.cwd();
const phraseRoot = join(root, "app", "src", "main", "assets", "learning", "phrases");

const categories = [
  {
    id: "rapid_responses",
    prefix: "react",
    pool: "reflex",
    title: { en: "Quick responses", vi: "Phản xạ tức thì" },
    lead: { zh: "你好！", pinyin: "Nǐ hǎo!", en: "Hello to you!", vi: "Xin chào!" },
    items: [
      ["老師，你好！", "Lǎo shī, nǐ hǎo!", "Chào thầy/cô!", "Teacher, hello to you!", "Hãy nhìn một người rồi đổi cách xưng hô và nói lại."],
      ["同學，你好！", "Tóng xué, nǐ hǎo!", "Chào bạn học!", "Classmate, hello to you!", "Hãy chào một bạn học thật nhanh, không nhìn lại câu."],
      ["大家，你們好！", "Dà jiā, nǐ men hǎo!", "Chào mọi người!", "Hello to all of you!", "Hãy tưởng tượng bước vào lớp và nói câu này thành tiếng."],
      ["老師，謝謝你！", "Lǎo shī, xiè xie nǐ!", "Cảm ơn thầy/cô!", "Teacher, thank you very much!", "Hãy đổi thầy/cô thành một người bạn muốn cảm ơn."],
      ["同學，不客氣！", "Tóng xué, bú kè qì!", "Bạn học, không có gì!", "Classmate, you are very welcome!", "Hãy đáp ngay sau khi tưởng tượng có người vừa cảm ơn mình."],
      ["老師，對不起！", "Lǎo shī, duì bù qǐ!", "Thưa thầy/cô, em xin lỗi!", "Teacher, I am very sorry!", "Hãy nghĩ ra một tình huống đi muộn và nói câu này."],
      ["同學，沒關係！", "Tóng xué, méi guān xì!", "Bạn học, không sao đâu!", "Classmate, that is quite alright!", "Hãy đáp lại ngay khi tưởng tượng một bạn vừa xin lỗi."],
      ["老師，再見！", "Lǎo shī, zài jiàn!", "Tạm biệt thầy/cô!", "Teacher, goodbye and see you!", "Hãy đổi người nghe rồi nói lại câu tạm biệt một lần."],
    ],
  },
  {
    id: "people_identity",
    prefix: "person",
    pool: "reflex",
    title: { en: "People and identity", vi: "Người và thân phận" },
    lead: { zh: "他是誰？", pinyin: "Tā shì shéi?", en: "Who is that person?", vi: "Người đó là ai?" },
    items: [
      ["我是學生。", "Wǒ shì xué shēng.", "Tôi là học sinh.", "I am a student.", "Hãy thay học sinh bằng nghề hoặc vai trò thật của bạn."],
      ["你是老師嗎？", "Nǐ shì lǎo shī ma?", "Bạn là giáo viên phải không?", "Are you a teacher?", "Hãy thay giáo viên bằng bác sĩ rồi hỏi lại."],
      ["他不是醫生。", "Tā bú shì yī shēng.", "Anh ấy không phải bác sĩ.", "He is not a doctor.", "Hãy đổi anh ấy thành cô ấy và nói lại câu phủ định."],
      ["她是護士。", "Tā shì hù shì.", "Cô ấy là y tá.", "She is a nurse.", "Hãy tự chọn một nghề khác trong bài và thay vào câu."],
      ["小安是工程師。", "Xiǎo ān shì gōng chéng shī.", "Tiểu An là kỹ sư.", "Xiao An is an engineer.", "Hãy đổi tên người và giữ nguyên nghề nghiệp."],
      ["王小明是我同學。", "Wáng xiǎo míng shì wǒ tóng xué.", "Vương Tiểu Minh là bạn học của tôi.", "Wang Xiaoming is my classmate.", "Hãy dùng tên một người thật và nói quan hệ của họ với bạn."],
      ["他是我哥哥。", "Tā shì wǒ gē ge.", "Anh ấy là anh trai tôi.", "He is my older brother.", "Hãy đổi anh trai thành em trai rồi nói lại."],
      ["她是我妹妹。", "Tā shì wǒ mèi mei.", "Cô ấy là em gái tôi.", "She is my younger sister.", "Hãy đổi em gái thành một người thân khác."],
    ],
  },
  {
    id: "countries_people",
    prefix: "country",
    pool: "reflex",
    title: { en: "Countries and people", vi: "Quốc gia và con người" },
    lead: { zh: "你是哪國人？", pinyin: "Nǐ shì nǎ guó rén?", en: "Which country are you from?", vi: "Bạn là người nước nào?" },
    items: [
      ["我是越南人。", "Wǒ shì yuè nán rén.", "Tôi là người Việt Nam.", "I am from Vietnam.", "Hãy trả lời bằng quốc tịch thật của bạn."],
      ["他是中國人。", "Tā shì zhōng guó rén.", "Anh ấy là người Trung Quốc.", "He is from China.", "Hãy đổi người và quốc gia để tạo một câu mới."],
      ["她是臺灣人。", "Tā shì tái wān rén.", "Cô ấy là người Đài Loan.", "She is from Taiwan.", "Hãy hỏi lại câu này dưới dạng câu hỏi có 嗎."],
      ["大衛是美國人。", "Dà wèi shì měi guó rén.", "David là người Mỹ.", "David is from America.", "Hãy đổi David thành một tên khác trong bài."],
      ["瑪麗是英國人。", "Mǎ lì shì yīng guó rén.", "Mary là người Anh.", "Mary is from Britain.", "Hãy phủ định trước, rồi nói lại câu đúng."],
      ["阮文日是哪國人？", "Ruǎn wén rì shì nǎ guó rén?", "Nguyễn Văn Nhật là người nước nào?", "Which country is Ruan Wenri from?", "Hãy thay tên bằng một người bạn và hỏi lại."],
      ["王老師也是越南人。", "Wáng lǎo shī yě shì yuè nán rén.", "Thầy/cô Vương cũng là người Việt Nam.", "Teacher Wang is also Vietnamese.", "Hãy dùng 也 để thêm một người cùng quốc tịch."],
      ["他們都是中國人。", "Tā men dōu shì zhōng guó rén.", "Họ đều là người Trung Quốc.", "They are all from China.", "Hãy dùng 都 để nói về một nhóm khác."],
    ],
  },
  {
    id: "things_questions",
    prefix: "thing",
    pool: "reflex",
    title: { en: "Things and questions", vi: "Đồ vật và câu hỏi" },
    lead: { zh: "這是什麼？", pinyin: "Zhè shì shén me?", en: "What is this thing?", vi: "Đây là cái gì?" },
    items: [
      ["這是中文書。", "Zhè shì zhōng wén shū.", "Đây là sách tiếng Trung.", "This is a Chinese book.", "Hãy chỉ vào một đồ vật thật và thay danh từ cuối câu."],
      ["那是中文詞典。", "Nà shì zhōng wén cí diǎn.", "Kia là từ điển tiếng Trung.", "That is a Chinese dictionary.", "Hãy đổi 那 thành 這 rồi nói lại."],
      ["這不是報紙。", "Zhè bú shì bào zhǐ.", "Đây không phải là báo.", "This is not a newspaper.", "Hãy nói tiếp một câu khẳng định cho biết đây là gì."],
      ["那是王老師的筆。", "Nà shì wáng lǎo shī de bǐ.", "Kia là bút của thầy/cô Vương.", "That pen belongs to Teacher Wang.", "Hãy thay chủ sở hữu bằng một người khác."],
      ["這是誰的書？", "Zhè shì shéi de shū?", "Đây là sách của ai?", "Whose book is this?", "Hãy nhìn một đồ vật gần bạn và hỏi nó của ai."],
      ["那是什麼？", "Nà shì shén me?", "Kia là cái gì?", "What is that thing?", "Hãy tự trả lời bằng một đồ vật trong bài."],
      ["這是哪本書？", "Zhè shì nǎ běn shū?", "Đây là quyển sách nào?", "Which book is this?", "Hãy đổi sách thành từ điển rồi hỏi lại."],
      ["這是書嗎？", "Zhè shì shū ma?", "Đây có phải là sách không?", "Is this a book?", "Hãy trả lời một lần bằng 是 và một lần bằng 不是."],
    ],
  },
  {
    id: "counting_objects",
    prefix: "count",
    pool: "application",
    title: { en: "Counting objects", vi: "Đếm đồ vật" },
    lead: { zh: "你有多少？", pinyin: "Nǐ yǒu duō shao?", en: "How many do you have?", vi: "Bạn có bao nhiêu?" },
    items: [
      ["我有一本書。", "Wǒ yǒu yì běn shū.", "Tôi có một quyển sách.", "I have one book.", "Hãy nhìn quanh và nói số sách thật bạn có."],
      ["他有兩本詞典。", "Tā yǒu liǎng běn cí diǎn.", "Anh ấy có hai quyển từ điển.", "He has two dictionaries.", "Hãy đổi 兩 thành một số khác và nói lại."],
      ["她有三支筆。", "Tā yǒu sān zhī bǐ.", "Cô ấy có ba cây bút.", "She has three pens.", "Hãy đếm bút gần bạn và tạo câu đúng với thực tế."],
      ["王老師有四張紙。", "Wáng lǎo shī yǒu sì zhāng zhǐ.", "Thầy/cô Vương có bốn tờ giấy.", "Teacher Wang has four sheets of paper.", "Hãy thay người, số và đồ vật để tạo câu mới."],
      ["小明有五本中文書。", "Xiǎo míng yǒu wǔ běn zhōng wén shū.", "Tiểu Minh có năm quyển sách tiếng Trung.", "Xiaoming has five Chinese books.", "Hãy nói số sách tiếng Trung bạn muốn có."],
      ["小安有六隻貓。", "Xiǎo ān yǒu liù zhī māo.", "Tiểu An có sáu con mèo.", "Xiao An has six cats.", "Hãy đổi mèo thành chó và tự chọn số lượng."],
      ["媽媽有七件衣服。", "Mā ma yǒu qī jiàn yī fú.", "Mẹ có bảy bộ quần áo.", "Mother has seven sets of clothes.", "Hãy dùng số thật hoặc số bạn đoán về quần áo của mình."],
      ["妹妹有八隻狗。", "Mèi mei yǒu bā zhī gǒu.", "Em gái có tám con chó.", "My younger sister has eight dogs.", "Hãy đổi chủ ngữ và con vật rồi nói lại."],
      ["老師有九把椅子。", "Lǎo shī yǒu jiǔ bǎ yǐ zi.", "Giáo viên có chín cái ghế.", "The teacher has nine chairs.", "Hãy nhìn một căn phòng và thay bằng số hợp lý hơn."],
      ["王老師有十個學生。", "Wáng lǎo shī yǒu shí ge xué shēng.", "Thầy/cô Vương có mười học sinh.", "Teacher Wang has ten students.", "Hãy đổi mười thành số học sinh trong một nhóm bạn biết."],
    ],
  },
  {
    id: "dates_phones",
    prefix: "date",
    pool: "application",
    title: { en: "Dates and phone numbers", vi: "Ngày và điện thoại" },
    lead: { zh: "今天幾月幾日？", pinyin: "Jīn tiān jǐ yuè jǐ rì?", en: "What is today's date?", vi: "Hôm nay là ngày mấy tháng mấy?" },
    items: [
      ["今天是五月二日。", "Jīn tiān shì wǔ yuè èr rì.", "Hôm nay là ngày 2 tháng 5.", "Today is the second of May.", "Hãy thay bằng ngày hôm nay và nói lại."],
      ["我的生日是六月八日。", "Wǒ de shēng rì shì liù yuè bā rì.", "Sinh nhật tôi là ngày 8 tháng 6.", "My birthday is on June eighth.", "Hãy nói ngày sinh thật của bạn."],
      ["媽媽的生日是七月九日。", "Mā ma de shēng rì shì qī yuè jiǔ rì.", "Sinh nhật mẹ là ngày 9 tháng 7.", "Mother's birthday is on July ninth.", "Hãy thay bằng ngày sinh của một người thân."],
      ["妹妹的生日是十月十日。", "Mèi mei de shēng rì shì shí yuè shí rì.", "Sinh nhật em gái là ngày 10 tháng 10.", "My sister's birthday is October tenth.", "Hãy đổi người và ngày tháng để tạo câu thật."],
      ["你的生日是幾月幾日？", "Nǐ de shēng rì shì jǐ yuè jǐ rì?", "Sinh nhật bạn là ngày mấy tháng mấy?", "What date is your birthday?", "Hãy hỏi một người thật rồi nghe câu trả lời."],
      ["他的電話號碼是多少？", "Tā de diàn huà hào mǎ shì duō shǎo?", "Số điện thoại của anh ấy là bao nhiêu?", "What is his telephone number?", "Hãy đổi anh ấy thành bạn và hỏi lại."],
      ["我的電話號碼是零九一二三四五六七八。", "Wǒ de diàn huà hào mǎ shì líng jiǔ yī èr sān sì wǔ liù qī bā.", "Số điện thoại của tôi là 0912345678.", "My telephone number is zero nine one two three four five six seven eight.", "Hãy đọc chậm số của bạn, mỗi chữ số một âm."],
      ["這個號碼是三一五。", "Zhè ge hào mǎ shì sān yī wǔ.", "Số này là 315.", "This number is three one five.", "Hãy tự nghĩ một số có ba chữ số rồi đọc từng số."],
      ["一年有三百六十五天。", "Yì nián yǒu sān bǎi liù shí wǔ tiān.", "Một năm có 365 ngày.", "One year has three hundred sixty-five days.", "Hãy tách số 365 thành trăm, chục và đơn vị rồi đọc lại."],
      ["二零二六年有三百六十五天。", "Èr líng èr liù nián yǒu sān bǎi liù shí wǔ tiān.", "Năm 2026 có 365 ngày.", "The year 2026 has three hundred sixty-five days.", "Hãy đổi năm bằng năm hiện tại và đọc từng chữ số."],
    ],
  },
  {
    id: "measure_words",
    prefix: "measure",
    pool: "application",
    title: { en: "Measure words", vi: "Lượng từ trong đời sống" },
    lead: { zh: "這是誰的？", pinyin: "Zhè shì shéi de?", en: "Who owns this thing?", vi: "Cái này là của ai?" },
    items: [
      ["這位先生是醫生。", "Zhè wèi xiān shēng shì yī shēng.", "Vị tiên sinh này là bác sĩ.", "This gentleman is a doctor.", "Hãy thay bác sĩ bằng một nghề khác."],
      ["那位太太是老師。", "Nà wèi tài tai shì lǎo shī.", "Vị phu nhân kia là giáo viên.", "That lady is a teacher.", "Hãy đổi 那 thành 這 và nói lại."],
      ["這個學生是小安。", "Zhè ge xué shēng shì xiǎo ān.", "Học sinh này là Tiểu An.", "This student is Xiao An.", "Hãy dùng tên một người thật thay cho Tiểu An."],
      ["這本書是我的。", "Zhè běn shū shì wǒ de.", "Quyển sách này là của tôi.", "This book belongs to me.", "Hãy chỉ vào một đồ vật của bạn và nói câu tương ứng."],
      ["那張紙是老師的。", "Nà zhāng zhǐ shì lǎo shī de.", "Tờ giấy kia là của giáo viên.", "That sheet of paper belongs to the teacher.", "Hãy đổi giấy thành một đồ vật phẳng khác trong bài."],
      ["這把刀是媽媽的。", "Zhè bǎ dāo shì mā ma de.", "Con dao này là của mẹ.", "This knife belongs to Mother.", "Hãy thay chủ sở hữu và giữ đúng lượng từ."],
      ["那張桌子是小明的。", "Nà zhāng zhuō zi shì xiǎo míng de.", "Cái bàn kia là của Tiểu Minh.", "That table belongs to Xiaoming.", "Hãy đổi bàn thành giấy và nói lại với 張."],
      ["這把椅子是妹妹的。", "Zhè bǎ yǐ zi shì mèi mei de.", "Cái ghế này là của em gái.", "This chair belongs to my younger sister.", "Hãy đổi em gái thành một người thân khác."],
      ["這件衣服是哥哥的。", "Zhè jiàn yī fú shì gē ge de.", "Bộ quần áo này là của anh trai.", "These clothes belong to my older brother.", "Hãy nói về một bộ quần áo thật của bạn."],
      ["河內有七條河。", "Hé nèi yǒu qī tiáo hé.", "Hà Nội có bảy con sông.", "Hanoi has seven rivers.", "Hãy thay địa điểm và số lượng để tạo một câu mới."],
    ],
  },
  {
    id: "have_animals",
    prefix: "have",
    pool: "thinking",
    title: { en: "Have and do not have", vi: "Có và không có" },
    lead: { zh: "你有什麼？", pinyin: "Nǐ yǒu shén me?", en: "What do you have?", vi: "Bạn có gì?" },
    items: [
      ["我有一隻貓。", "Wǒ yǒu yì zhī māo.", "Tôi có một con mèo.", "I have one cat.", "Hãy trả lời bằng con vật bạn có hoặc muốn có."],
      ["我沒有狗。", "Wǒ méi yǒu gǒu.", "Tôi không có chó.", "I do not have a dog.", "Hãy nói một thứ bạn thật sự không có."],
      ["小明有兩隻雞。", "Xiǎo míng yǒu liǎng zhī jī.", "Tiểu Minh có hai con gà.", "Xiaoming has two chickens.", "Hãy đổi con vật và tự chọn số lượng."],
      ["小麗有三隻鴨。", "Xiǎo lì yǒu sān zhī yā.", "Tiểu Lệ có ba con vịt.", "Xiao Li has three ducks.", "Hãy hỏi ngược lại Tiểu Lệ có vịt không."],
      ["妹妹有四條魚。", "Mèi mei yǒu sì tiáo yú.", "Em gái có bốn con cá.", "My younger sister has four fish.", "Hãy đổi chủ ngữ thành một người khác trong gia đình."],
      ["王先生有五頭牛。", "Wáng xiān shēng yǒu wǔ tóu niú.", "Ông Vương có năm con bò.", "Mr Wang has five cows.", "Hãy đổi bò thành heo và giữ lượng từ 頭."],
      ["阮太太有六頭豬。", "Ruǎn tài tai yǒu liù tóu zhū.", "Bà Nguyễn có sáu con heo.", "Mrs Ruan has six pigs.", "Hãy đổi số sáu thành một số khác rồi nói lại."],
      ["媽媽有七頭羊。", "Mā ma yǒu qī tóu yáng.", "Mẹ có bảy con cừu.", "Mother has seven sheep.", "Hãy tạo một câu mới với 頭 và một con vật lớn."],
      ["弟弟有一條蛇。", "Dì di yǒu yì tiáo shé.", "Em trai có một con rắn.", "My younger brother has one snake.", "Hãy đổi câu này sang phủ định bằng 沒有."],
      ["小安沒有貓。", "Xiǎo ān méi yǒu māo.", "Tiểu An không có mèo.", "Xiao An does not have a cat.", "Hãy nói tiếp một câu cho biết Tiểu An có con gì."],
    ],
  },
];

function chineseGrammar(text) {
  if (text.includes("沒有")) return "S + 沒有 + N。";
  if (text.includes("有")) return "S + 有 + N。";
  if (text.includes("不是")) return "S + 不是 + N。";
  if (text.includes("是")) return "S + 是 + N。";
  if (text.includes("你好")) return "N + 你好！";
  if (text.includes("好")) return "N + 好！";
  if (text.includes("謝謝")) return "N + 謝謝 + N！";
  if (text.includes("不客氣")) return "N + 不客氣！";
  if (text.includes("對不起")) return "N + 對不起！";
  if (text.includes("沒關係")) return "N + 沒關係！";
  return "N + 再見！";
}

function englishGrammar(categoryId) {
  return {
    rapid_responses: "N + V + O.",
    people_identity: "S + be + N.",
    countries_people: "S + be + Place.",
    things_questions: "S + be + O.",
    counting_objects: "S + have + Num + N.",
    dates_phones: "S + be + Time.",
    measure_words: "S + be + N.",
    have_animals: "S + have + O.",
  }[categoryId];
}

function writeLanguage(tag, makePhrase) {
  const dir = join(phraseRoot, tag);
  mkdirSync(dir, { recursive: true });
  const currentIds = new Set(categories.map(({ id }) => id));
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    if (entry.isFile() && entry.name.endsWith(".json") && !currentIds.has(entry.name.slice(0, -5))) {
      unlinkSync(join(dir, entry.name));
    }
  }
  for (const category of categories) {
    const phrases = category.items.map((item, index) => makePhrase(category, item, index));
    writeFileSync(join(dir, `${category.id}.json`), `${JSON.stringify(phrases, null, 2)}\n`, "utf8");
  }
}

writeLanguage("zh-Hant-TW", (category, [zh, pinyin, vi, , note], index) => ({
  id: `${category.prefix}_${String(index + 1).padStart(3, "0")}`,
  level: "A1",
  frequency: index < 4 ? 5 : 4,
  text: { "zh-Hant-TW": zh, vi },
  reading: { "zh-Hant-TW": pinyin },
  note: { vi: note },
  grammar: { "zh-Hant-TW": chineseGrammar(zh) },
  leadIn: { "zh-Hant-TW": category.lead.zh, vi: category.lead.vi },
  leadInReading: { "zh-Hant-TW": category.lead.pinyin },
}));

writeLanguage("en-US", (category, [, , vi, en, note], index) => ({
  id: `${category.prefix}_${String(index + 1).padStart(3, "0")}`,
  level: "A1",
  frequency: index < 4 ? 5 : 4,
  text: { "en-US": en, vi },
  note: { vi: note },
  grammar: { "en-US": englishGrammar(category.id) },
  leadIn: { "en-US": category.lead.en, vi: category.lead.vi },
}));

const manifest = {
  formatVersion: 1,
  meaningLanguage: "vi",
  languages: [
    { tag: "en-US", name: "English", speech: "en-US", levels: ["A1"] },
    {
      tag: "zh-Hant-TW",
      name: "繁體中文",
      speech: "zh-TW",
      readingSystem: "pinyin",
      levels: ["A1"],
      simplestFirst: true,
      startWith: categories.map(({ id }) => id),
    },
  ],
  pools: [
    { id: "reflex", weight: 40 },
    { id: "application", weight: 40 },
    { id: "thinking", weight: 20 },
  ],
  levelPools: {},
  categories: categories.map(({ id, prefix, pool, title }) => ({ id, idPrefix: prefix, pool, title })),
};

writeFileSync(
  join(root, "app", "src", "main", "assets", "learning", "manifest.json"),
  `${JSON.stringify(manifest, null, 2)}\n`,
  "utf8",
);

console.log(`Generated ${categories.reduce((sum, category) => sum + category.items.length, 0)} beginner items in ${categories.length} categories.`);
