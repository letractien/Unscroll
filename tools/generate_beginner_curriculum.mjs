import { mkdirSync, readdirSync, unlinkSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { pinyin } from "./pinyin.mjs";
import { questions } from "./curriculum_questions.mjs";
import { run as checkLessons } from "./check_lessons.mjs";

const root = process.cwd();
const phraseRoot = join(root, "app", "src", "main", "assets", "learning", "phrases");

const categories = [
  {
    id: "rapid_responses",
    prefix: "react",
    pool: "reflex",
    title: { en: "Quick responses", vi: "Phản xạ tức thì" },
    items: [
      ["老師，你好！", "Lǎo shī, nǐ hǎo!", "Chào thầy/cô!", "Hello to you, teacher!", "Hãy nhìn một người rồi đổi cách xưng hô và nói lại."],
      ["同學，你好！", "Tóng xué, nǐ hǎo!", "Chào bạn học!", "Hello to you, classmate!", "Hãy chào một bạn học thật nhanh, không nhìn lại câu."],
      ["老師、同學，大家好！", "Lǎo shī, tóng xué, dà jiā hǎo!", "Chào thầy cô và các bạn!", "Hello, teacher and classmates!", "Hãy tưởng tượng bước vào lớp và nói câu này thành tiếng.", "N + 大家好！"],
      ["老師，謝謝你！", "Lǎo shī, xiè xie nǐ!", "Cảm ơn thầy/cô!", "Teacher, thank you very much!", "Hãy đổi thầy/cô thành một người bạn muốn cảm ơn."],
      ["同學，不客氣！", "Tóng xué, bú kè qì!", "Bạn học, không có gì!", "Classmate, you are very welcome!", "Hãy đáp ngay sau khi tưởng tượng có người vừa cảm ơn mình."],
      ["老師，對不起！", "Lǎo shī, duì bù qǐ!", "Thưa thầy/cô, em xin lỗi!", "Teacher, I am very sorry!", "Hãy nghĩ ra một tình huống đi muộn và nói câu này."],
      ["同學，沒關係！", "Tóng xué, méi guān xì!", "Bạn học, không sao đâu!", "Classmate, that is quite alright!", "Hãy đáp lại ngay khi tưởng tượng một bạn vừa xin lỗi."],
      ["老師，再見！", "Lǎo shī, zài jiàn!", "Tạm biệt thầy/cô!", "Goodbye to you, teacher!", "Hãy đổi người nghe rồi nói lại câu tạm biệt một lần."],
    ],
  },
  {
    id: "people_identity",
    prefix: "person",
    pool: "reflex",
    title: { en: "People and identity", vi: "Người và thân phận" },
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
    items: [
      ["這是中文書。", "Zhè shì zhōng wén shū.", "Đây là sách tiếng Trung.", "This is a Chinese book.", "Hãy chỉ vào một đồ vật thật và thay danh từ cuối câu."],
      ["那是中文辭典。", "Nà shì zhōng wén cí diǎn.", "Kia là từ điển tiếng Trung.", "That is a Chinese dictionary.", "Hãy đổi 那 thành 這 rồi nói lại."],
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
    items: [
      ["我有一本書。", "Wǒ yǒu yì běn shū.", "Tôi có một quyển sách.", "I have one book.", "Hãy nhìn quanh và nói số sách thật bạn có."],
      ["他有兩本辭典。", "Tā yǒu liǎng běn cí diǎn.", "Anh ấy có hai quyển từ điển.", "He has two dictionaries.", "Hãy đổi 兩 thành một số khác và nói lại."],
      ["她有三支筆。", "Tā yǒu sān zhī bǐ.", "Cô ấy có ba cây bút.", "She has three pens.", "Hãy đếm bút gần bạn và tạo câu đúng với thực tế."],
      ["王老師有四張紙。", "Wáng lǎo shī yǒu sì zhāng zhǐ.", "Thầy/cô Vương có bốn tờ giấy.", "Teacher Wang has four sheets of paper.", "Hãy thay người, số và đồ vật để tạo câu mới."],
      ["小明有五本中文書。", "Xiǎo míng yǒu wǔ běn zhōng wén shū.", "Tiểu Minh có năm quyển sách tiếng Trung.", "Xiaoming has five Chinese books.", "Hãy nói số sách tiếng Trung bạn muốn có."],
      ["小安有六隻貓。", "Xiǎo ān yǒu liù zhī māo.", "Tiểu An có sáu con mèo.", "Xiao An has six cats.", "Hãy đổi mèo thành chó và tự chọn số lượng."],
      ["媽媽有七件衣服。", "Mā ma yǒu qī jiàn yī fú.", "Mẹ có bảy chiếc áo.", "Mother has seven pieces of clothing.", "Hãy nói bạn có mấy chiếc áo, dùng số thật hoặc số bạn đoán."],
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
    items: [
      ["今天是五月二日。", "Jīn tiān shì wǔ yuè èr rì.", "Hôm nay là ngày 2 tháng 5.", "Today is the second of May.", "Hãy thay bằng ngày hôm nay và nói lại."],
      ["我的生日是六月八日。", "Wǒ de shēng rì shì liù yuè bā rì.", "Sinh nhật tôi là ngày 8 tháng 6.", "My birthday is on June eighth.", "Hãy nói ngày sinh thật của bạn."],
      ["媽媽的生日是七月九日。", "Mā ma de shēng rì shì qī yuè jiǔ rì.", "Sinh nhật mẹ là ngày 9 tháng 7.", "Mother's birthday is on July ninth.", "Hãy thay bằng ngày sinh của một người thân."],
      ["妹妹的生日是十月十日。", "Mèi mei de shēng rì shì shí yuè shí rì.", "Sinh nhật em gái là ngày 10 tháng 10.", "My sister's birthday is October tenth.", "Hãy đổi người và ngày tháng để tạo câu thật."],
      ["你的生日是幾月幾日？", "Nǐ de shēng rì shì jǐ yuè jǐ rì?", "Sinh nhật bạn là ngày mấy tháng mấy?", "What date is your birthday?", "Hãy hỏi một người thật rồi nghe câu trả lời."],
      ["他的電話號碼是多少？", "Tā de diàn huà hào mǎ shì duō shǎo?", "Số điện thoại của anh ấy là bao nhiêu?", "What is his telephone number?", "Hãy đổi anh ấy thành bạn và hỏi lại."],
      null, // retired: sentence removed on request, its id is never reused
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
    items: [
      ["這位先生是醫生。", "Zhè wèi xiān shēng shì yī shēng.", "Vị tiên sinh này là bác sĩ.", "This gentleman is a doctor.", "Hãy thay bác sĩ bằng một nghề khác."],
      ["那位太太是老師。", "Nà wèi tài tai shì lǎo shī.", "Vị phu nhân kia là giáo viên.", "That lady is a teacher.", "Hãy đổi 那 thành 這 và nói lại."],
      ["這個學生是小安。", "Zhè ge xué shēng shì xiǎo ān.", "Học sinh này là Tiểu An.", "This student is Xiao An.", "Hãy dùng tên một người thật thay cho Tiểu An."],
      ["這本書是我的。", "Zhè běn shū shì wǒ de.", "Quyển sách này là của tôi.", "This book belongs to me.", "Hãy chỉ vào một đồ vật của bạn và nói câu tương ứng."],
      ["那張紙是老師的。", "Nà zhāng zhǐ shì lǎo shī de.", "Tờ giấy kia là của giáo viên.", "That sheet of paper belongs to the teacher.", "Hãy đổi giấy thành một đồ vật phẳng khác trong bài."],
      ["這把刀是媽媽的。", "Zhè bǎ dāo shì mā ma de.", "Con dao này là của mẹ.", "This knife belongs to Mother.", "Hãy thay chủ sở hữu và giữ đúng lượng từ."],
      ["那張桌子是小明的。", "Nà zhāng zhuō zi shì xiǎo míng de.", "Cái bàn kia là của Tiểu Minh.", "That table belongs to Xiaoming.", "Hãy đổi bàn thành giấy và nói lại với 張."],
      ["這把椅子是妹妹的。", "Zhè bǎ yǐ zi shì mèi mei de.", "Cái ghế này là của em gái.", "This chair belongs to my younger sister.", "Hãy đổi em gái thành một người thân khác."],
      ["這件衣服是哥哥的。", "Zhè jiàn yī fú shì gē ge de.", "Chiếc áo này là của anh trai.", "This piece of clothing belongs to my older brother.", "Hãy nói về một chiếc áo thật của bạn."],
      ["河內有七條河。", "Hé nèi yǒu qī tiáo hé.", "Hà Nội có bảy con sông.", "Hanoi has seven rivers.", "Hãy thay địa điểm và số lượng để tạo một câu mới."],
    ],
  },
  {
    id: "have_animals",
    prefix: "have",
    pool: "thinking",
    title: { en: "Have and do not have", vi: "Có và không có" },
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
  {
    id: "longer_sentences",
    prefix: "long",
    pool: "application",
    title: { en: "Longer sentences", vi: "Câu mở rộng" },
    items: [
      ["我哥哥有兩本中文辭典。", "Wǒ gē ge yǒu liǎng běn zhōng wén cí diǎn.", "Anh trai tôi có hai quyển từ điển tiếng Trung.", "My older brother has two Chinese dictionaries.", "Hãy đổi người, số lượng và loại sách rồi nói lại.", "S + 有 + Num+M + N。", "S + have + Num + N."],
      ["王老師的學生都是越南人。", "Wáng lǎo shī de xué shēng dōu shì yuè nán rén.", "Học sinh của thầy/cô Vương đều là người Việt Nam.", "Teacher Wang's students are all Vietnamese.", "Hãy dùng 的 và 都 để nói về một nhóm người khác.", "N + 的 + N + 都是 + N。", "S + be + all + N."],
      ["那三本中文書是我妹妹的。", "Nà sān běn zhōng wén shū shì wǒ mèi mei de.", "Ba quyển sách tiếng Trung kia là của em gái tôi.", "Those three Chinese books belong to my younger sister.", "Hãy đổi số lượng, đồ vật và chủ sở hữu.", "那 + Num+M + N + 是 + N + 的。", "Those + Num + N + belong + to + N."],
      ["我們家有一隻貓和兩隻狗。", "Wǒ men jiā yǒu yì zhī māo hàn liǎng zhī gǒu.", "Nhà chúng tôi có một con mèo và hai con chó.", "Our family has one cat and two dogs.", "Hãy kể hai thứ có trong nhà bạn bằng một câu.", "S + 有 + Num+M + N + 和 + Num+M + N。", "S + have + Num + N + and + Num + N."],
      ["這位醫生是我同學的爸爸。", "Zhè wèi yī shēng shì wǒ tóng xué de bà ba.", "Vị bác sĩ này là bố của bạn học tôi.", "This doctor is my classmate's father.", "Hãy giới thiệu một người qua quan hệ với người khác.", "這 + M + N + 是 + N + 的 + N。", "This + N + be + N."],
      ["桌子上的那支筆是老師的。", "Zhuō zi shàng de nà zhī bǐ shì lǎo shī de.", "Cây bút trên bàn kia là của giáo viên.", "The pen on that table belongs to the teacher.", "Hãy tả một đồ vật theo vị trí rồi nói nó của ai.", "Place + 的 + 那 + M + N + 是 + N + 的。", "The + N + Place + belongs + to + N."],
      ["我朋友的媽媽是護士。", "Wǒ péng yǒu de mā ma shì hù shì.", "Mẹ của bạn tôi là y tá.", "My friend's mother is a nurse.", "Hãy nói nghề của người thân một người bạn.", "N + 的 + N + 是 + N。", "S + be + N."],
      ["他姐姐也有三件新衣服。", "Tā jiě jie yě yǒu sān jiàn xīn yī fú.", "Chị gái anh ấy cũng có ba chiếc áo mới.", "His older sister also has three new pieces of clothing.", "Hãy dùng 也 để thêm một người có cùng thứ.", "S + 也 + 有 + Num+M + N。", "S + also + have + Num + N."],
      ["今天是我弟弟的生日。", "Jīn tiān shì wǒ dì di de shēng rì.", "Hôm nay là sinh nhật em trai tôi.", "Today is my younger brother's birthday.", "Hãy đổi người rồi nói lại câu này.", "Time + 是 + N + 的 + 生日。", "Time + be + N."],
      ["那個高的男生是我哥哥。", "Nà ge gāo de nán shēng shì wǒ gē ge.", "Chàng trai cao kia là anh trai tôi.", "That tall boy is my older brother.", "Hãy tả một người rồi giới thiệu đó là ai.", "那 + M + Adj + 的 + N + 是 + N。", "That + Adj + N + be + N."],
    ],
  },
  {
    id: "linked_sentences",
    prefix: "link",
    pool: "thinking",
    title: { en: "Linking ideas", vi: "Câu ghép ý" },
    items: [
      ["我是越南人，他也是越南人。", "Wǒ shì yuè nán rén, tā yě shì yuè nán rén.", "Tôi là người Việt Nam, anh ấy cũng là người Việt Nam.", "I am Vietnamese, and he is Vietnamese too.", "Hãy đổi quốc tịch và người thứ hai rồi nói lại.", "S + 是 + N， + S + 也 + 是 + N。", "S + be + N, + and + S + be + N + too."],
      ["我沒有狗，可是我有兩隻貓。", "Wǒ méi yǒu gǒu, kě shì wǒ yǒu liǎng zhī māo.", "Tôi không có chó, nhưng tôi có hai con mèo.", "I do not have a dog, but I have two cats.", "Hãy nói một thứ bạn không có và một thứ bạn có.", "S + 沒有 + N， + 可是 + S + 有 + N。", "S + do + not + have + N, + but + S + have + N."],
      ["他不是老師，他是我們的同學。", "Tā bú shì lǎo shī, tā shì wǒ men de tóng xué.", "Anh ấy không phải giáo viên mà là bạn học của chúng tôi.", "He is not a teacher but our classmate.", "Hãy phủ định một vai trò rồi nói vai trò đúng.", "S + 不是 + N， + S + 是 + N。", "S + be + not + N + but + N."],
      ["這本是中文書，那本是中文辭典。", "Zhè běn shì zhōng wén shū, nà běn shì zhōng wén cí diǎn.", "Quyển này là sách tiếng Trung, quyển kia là từ điển tiếng Trung.", "This one is a Chinese book, and that one is a Chinese dictionary.", "Hãy chỉ hai đồ vật gần và xa rồi gọi tên chúng.", "這 + M + 是 + N， + 那 + M + 是 + N。", "This + N + be + N, + and + that + N + be + N."],
      ["爸爸是工程師，媽媽是醫生。", "Bà ba shì gōng chéng shī, mā ma shì yī shēng.", "Bố là kỹ sư, mẹ là bác sĩ.", "Dad is an engineer, and Mom is a doctor.", "Hãy nói nghề của hai người trong gia đình bạn.", "S + 是 + N， + S + 是 + N。", "S + be + N, + and + S + be + N."],
      ["哥哥有一本書，姐姐有兩支筆。", "Gē ge yǒu yì běn shū, jiě jie yǒu liǎng zhī bǐ.", "Anh trai có một quyển sách, chị gái có hai cây bút.", "My brother has one book, and my sister has two pens.", "Hãy đổi đồ vật và nhớ đổi cả lượng từ.", "S + 有 + Num+M + N， + S + 有 + Num+M + N。", "S + have + Num + N, + and + S + have + Num + N."],
      ["小安和小麗都是我的朋友。", "Xiǎo ān hàn xiǎo lì dōu shì wǒ de péng yǒu.", "Tiểu An và Tiểu Lệ đều là bạn của tôi.", "Xiao An and Xiao Li are both my friends.", "Hãy dùng 和 và 都 để nói về hai người khác.", "N + 和 + N + 都是 + N。", "N + and + N + be + both + N."],
      ["我們老師很好，同學也很好。", "Wǒ men lǎo shī hěn hǎo, tóng xué yě hěn hǎo.", "Giáo viên của chúng tôi rất tốt, các bạn học cũng rất tốt.", "Our teacher is very nice, and our classmates are nice too.", "Hãy khen hai người hoặc hai nhóm trong một câu.", "S + 很 + Adj， + S + 也 + 很 + Adj。", "S + be + very + Adj, + and + S + be + Adj + too."],
      ["他有很多書，可是沒有辭典。", "Tā yǒu hěn duō shū, kě shì méi yǒu cí diǎn.", "Anh ấy có rất nhiều sách nhưng không có từ điển.", "He has many books, but he has no dictionary.", "Hãy nói bạn có nhiều thứ gì nhưng thiếu thứ gì.", "S + 有 + 很多 + N， + 可是 + 沒有 + N。", "S + have + many + N, + but + S + have + no + N."],
      ["今天不是五月一日，是五月二日。", "Jīn tiān bú shì wǔ yuè yī rì, shì wǔ yuè èr rì.", "Hôm nay không phải ngày 1 tháng 5 mà là ngày 2 tháng 5.", "Today is not May first but May second.", "Hãy sửa một ngày sai thành ngày đúng hôm nay.", "Time + 不是 + N， + 是 + N。", "Time + be + not + N + but + N."],
    ],
  },
  {
    id: "asking_correcting",
    prefix: "ask",
    pool: "application",
    title: { en: "Asking and correcting", vi: "Hỏi lại và đính chính" },
    items: [
      ["阮先生，您好！", null, "Chào ông Nguyễn ạ!", "Hello to you, Mr Ruan!", "Hãy chào một người lớn tuổi bằng 您 thay vì 你.", "N + 您好！", "Hello + to + N."],
      ["你是不是學生？", null, "Bạn có phải là học sinh không?", "Are you a student?", "Hãy hỏi lại câu này với một nghề nghiệp khác.", "S + 是不是 + N？", "Be + S + N?"],
      ["他是不是阮老師？", null, "Anh ấy có phải là thầy Nguyễn không?", "Is he Teacher Ruan?", "Hãy đổi thầy Nguyễn thành một người khác rồi hỏi lại.", "S + 是不是 + N？", "Be + S + N?"],
      ["不是，我是越南人。", null, "Không phải, tôi là người Việt Nam.", "No, I am from Vietnam.", "Hãy trả lời câu hỏi này bằng quốc tịch thật của bạn.", "不是， + S + 是 + N。", "No, + S + be + from + Place."],
      ["那不是辭典，而是中文書。", null, "Đó không phải từ điển mà là sách tiếng Trung.", "That is not a dictionary but a Chinese book.", "Hãy chỉ một đồ vật và sửa lại một tên gọi sai về nó.", "S + 不是 + N， + 而是 + N。", "S + be + not + N + but + N."],
      ["他不是醫生，而是工程師。", null, "Anh ấy không phải bác sĩ mà là kỹ sư.", "He is not a doctor but an engineer.", "Hãy đổi cả hai nghề trong câu rồi nói lại.", "S + 不是 + N， + 而是 + N。", "S + be + not + N + but + N."],
      ["我們兩個人也都是越南人。", null, "Hai chúng tôi cũng đều là người Việt Nam.", "The two of us are Vietnamese too.", "Hãy dùng 兩 để nói về hai người bạn khác.", "S + 兩 + M + 人 + 也 + 都是 + N。", "N + of + us + be + N + too."],
      ["你們是不是同學？", null, "Các bạn có phải là bạn học không?", "Are you two classmates?", "Hãy hỏi về hai người khác bằng cùng cách hỏi này.", "S + 是不是 + N？", "Be + S + N?"],
    ],
  },
  {
    id: "large_numbers",
    prefix: "num",
    pool: "thinking",
    title: { en: "Large numbers", vi: "Số lớn" },
    items: [
      null, // retired: sentence removed on request, its id is never reused
      null, // retired: sentence removed on request, its id is never reused
      ["也可以說一百二。", null, "Cũng có thể nói gọn là “một trăm hai”.", "You can also say one twenty.", "Hãy nói gọn số ba nghìn năm trăm theo cách tương tự.", "也 + 可以 + 說 + Num。", "S + can + also + say + Num."],
      null, // retired: sentence removed on request, its id is never reused
      ["我們學校有兩千個學生。", null, "Trường chúng tôi có hai nghìn học sinh.", "Our school has two thousand students.", "Hãy đoán số học sinh của một trường bạn biết rồi nói lại.", "S + 有 + Num+M + N。", "S + have + Num + N."],
      null, // retired: sentence removed on request, its id is never reused
      null, // retired: sentence removed on request, its id is never reused
      ["一百個一萬是一百萬。", null, "Một trăm lần một vạn là một triệu.", "One hundred times ten thousand is one million.", "Hãy đọc số ba triệu theo đơn vị trăm vạn.", "Num + 個 + Num + 是 + Num。", "Num + times + Num + be + Num."],
      ["十個一百萬是一千萬。", null, "Mười lần một triệu là mười triệu.", "Ten times one million is ten million.", "Hãy đọc số ba mươi triệu theo đơn vị nghìn vạn.", "Num + 個 + Num + 是 + Num。", "Num + times + Num + be + Num."],
      ["十個一千萬是一億。", null, "Mười lần mười triệu là một trăm triệu.", "Ten times ten million is one hundred million.", "Hãy đọc số chín trăm tám mươi triệu bằng đơn vị lớn nhất.", "Num + 個 + Num + 是 + Num。", "Num + times + Num + be + Num."],
      ["我家有三百零七本書。", null, "Nhà tôi có ba trăm linh bảy quyển sách.", "My home has three hundred and seven books.", "Hãy đọc một số có chữ số không ở giữa, chỉ đọc một lần 零.", "S + 有 + 三百零七 + M + N。", "S + have + Num + N."],
      ["我們學校有一千兩百個學生。", null, "Trường chúng tôi có một nghìn hai trăm học sinh.", "Our school has one thousand two hundred students.", "Hãy đọc 1200 và 2200 theo cách này.", "S + 有 + 一千兩百 + M + N。", "S + have + Num + N."],
      ["我家有一百一十本書。", null, "Nhà tôi có một trăm mười quyển sách.", "My home has one hundred and ten books.", "Hãy đọc 210 và 310, nhớ đọc đủ chữ 一 trước 十.", "S + 有 + 一百一十 + M + N。", "S + have + Num + N."],
    ],
  },
  {
    id: "more_words",
    prefix: "word",
    pool: "reflex",
    title: { en: "More everyday words", vi: "Từ bổ sung" },
    items: [
      ["那位是王小姐。", null, "Vị kia là cô Vương.", "That lady is Miss Wang.", "Hãy giới thiệu một người phụ nữ trẻ bằng họ của người đó.", "那 + 位 + 是 + N。", "N + be + Miss + N."],
      ["那是我朋友阿南。", null, "Đó là bạn của tôi, A Nam.", "That is my friend A Nan.", "Hãy giới thiệu một người bạn bằng tên thân mật.", "那 + 是 + 我 + 朋友 + N。", "S + be + my + friend + N."],
      ["對不起，我不知道。", null, "Xin lỗi, tôi không biết.", "Sorry, I do not know.", "Hãy trả lời một câu hỏi mà bạn chưa biết đáp án.", "S + 不 + 知道。", "S + do + not + know."],
      ["我家有一張床。", null, "Nhà tôi có một cái giường.", "My home has one bed.", "Hãy kể một đồ đạc khác trong nhà cùng lượng từ của nó.", "S + 有 + Num+M + N。", "S + have + Num + N."],
      ["前面是一條路。", null, "Phía trước là một con đường.", "There is a road ahead.", "Hãy nói phía trước bạn đang có gì.", "Place + 是 + Num+M + N。", "There + be + N + Place."],
      ["我有一件事情要問你。", null, "Tôi có một việc muốn hỏi bạn.", "I have something to ask you.", "Hãy mở lời hỏi một người bạn bằng câu này.", "S + 有 + Num+M + N + 要 + V + O。", "S + have + O + to + V + O."],
      ["這是第二課。", null, "Đây là bài thứ hai.", "This is the second lesson.", "Hãy nói số thứ tự của bài bạn sẽ học tiếp theo.", "這 + 是 + 第 + Num + 課。", "This + be + N."],
      ["今天是星期二。", null, "Hôm nay là thứ Ba.", "It is Tuesday today.", "Hãy nói hôm nay và ngày mai là thứ mấy.", "Time + 是 + 星期 + Num。", "It + be + N + today."],
    ],
  },
  {
    id: "titles_family",
    prefix: "title",
    pool: "reflex",
    title: { en: "Titles and family", vi: "Xưng hô và người thân" },
    items: [
      ["王先生是我的老師。", null, "Ông Vương là thầy giáo của tôi.", "Mr. Wang is my teacher.", "Hãy thay họ Vương bằng họ một người thầy cô của bạn.", "N + 先生 + 是 + 我的 + N。", "Mr. + N + be + my + N."],
      ["王太太不是老師，是醫生。", null, "Bà Vương không phải giáo viên mà là bác sĩ.", "Mrs. Wang is not a teacher, she is a doctor.", "Hãy đổi họ và hai nghề rồi nói lại.", "N + 太太 + 不是 + N， + 是 + N。", "Mrs. + N + be + not + N, + she + be + N."],
      ["小姐，你是臺灣人嗎？", null, "Cô ơi, cô là người Đài Loan phải không?", "Miss, are you from Taiwan?", "Hãy hỏi một người phụ nữ trẻ về quốc tịch bằng cách gọi 小姐.", "小姐， + S + 是 + N + 嗎？", "Miss, + be + S + N?"],
      ["阿南是我弟弟。", null, "A Nam là em trai tôi.", "A Nan is my younger brother.", "Hãy đặt 阿 trước tên một người thân thật của bạn.", "阿 + N + 是 + 我 + N。", "N + be + my + N."],
      ["我和弟弟都是學生。", null, "Tôi và em trai đều là học sinh.", "My younger brother and I are both students.", "Hãy dùng 和 nối bạn với một người thân rồi nói lại.", "N + 和 + N + 都是 + N。", "N + and + N + be + both + N."],
      ["對不起，我不知道他是誰。", null, "Xin lỗi, tôi không biết anh ấy là ai.", "Sorry, I do not know who he is.", "Hãy dùng câu này khi bạn không biết một người là ai.", "S + 不知道 + S + 是誰。", "S + do + not + know + who + S + be."],
      ["知道，大家都知道王老師。", null, "Biết, mọi người đều biết thầy Vương.", "Yes, everyone knows Teacher Wang.", "Hãy thay thầy Vương bằng một người nổi tiếng trong lớp.", "大家 + 都 + 知道 + N。", "Everyone + knows + N."],
      ["太太，這是您的書。", null, "Thưa bà, đây là sách của bà.", "Madam, this is your book.", "Hãy đưa một đồ vật cho người lớn bằng 您.", "N， + 這 + 是 + 您的 + N。", "N, + this + be + your + N."],
    ],
  },
  {
    id: "names_places",
    prefix: "name",
    pool: "reflex",
    title: { en: "Names and places", vi: "Tên người và nơi chốn" },
    items: [
      ["大衛和瑪麗是同學。", null, "David và Mary là bạn học.", "David and Mary are classmates.", "Hãy nối hai tên người bằng 和 rồi nói họ là ai của nhau.", "N + 和 + N + 是 + N。", "N + and + N + be + N."],
      ["阮文日在臺灣學中文。", null, "Nguyễn Văn Nhật học tiếng Trung ở Đài Loan.", "Ruan Wenri studies Chinese in Taiwan.", "Hãy đổi tên người và nơi học rồi nói lại.", "N + 在 + Place + 學 + N。", "N + studies + N + in + Place."],
      ["不是，小安是美國人。", null, "Không phải, Tiểu An là người Mỹ.", "No, Xiao An is from America.", "Hãy đính chính quốc tịch của một người bạn.", "不是， + N + 是 + N。", "No, + N + be + from + Place."],
      ["不是，那是報紙。", null, "Không phải, đó là tờ báo.", "No, that is a newspaper.", "Hãy chỉ một đồ vật và đính chính bằng đúng tên của nó.", "不是， + 那 + 是 + N。", "No, + that + be + N."],
      ["王小明有一支筆。", null, "Vương Tiểu Minh có một cây bút.", "Wang Xiaoming has a pen.", "Hãy đổi tên người và số cây bút rồi nói lại.", "N + 有 + Num+M + N。", "N + have + Num + N."],
      ["她是護士，也是我妹妹。", null, "Cô ấy là y tá, cũng là em gái tôi.", "She is a nurse and also my younger sister.", "Hãy giới thiệu một người qua hai vai trò bằng 也.", "S + 是 + N， + 也 + 是 + N。", "S + be + N + and + also + N."],
      ["不客氣，再見！", null, "Không có gì, tạm biệt!", "You are welcome, goodbye!", "Hãy đáp lời cảm ơn rồi chào tạm biệt ngay.", "不客氣， + 再見！", "You + be + welcome, + goodbye!"],
      ["沒關係，我們都是同學。", null, "Không sao, chúng ta đều là bạn học.", "It is alright, we are all classmates.", "Hãy đáp lại lời xin lỗi bằng câu này.", "沒關係， + S + 都是 + N。", "It + be + alright, + S + be + all + N."],
    ],
  },
  {
    id: "animals_nature",
    prefix: "animal",
    pool: "application",
    title: { en: "Animals at home and outside", vi: "Động vật và thiên nhiên" },
    items: [
      ["他家有三隻雞和兩隻鴨。", null, "Nhà anh ấy có ba con gà và hai con vịt.", "His family has three chickens and two ducks.", "Hãy đổi số lượng hai con vật rồi nói lại.", "S + 有 + Num+M + N + 和 + Num+M + N。", "S + have + Num + N + and + Num + N."],
      ["那頭牛很大。", null, "Con bò kia rất to.", "That cow is very big.", "Hãy tả một con vật khác bằng 很.", "那 + M + N + 很 + Adj。", "That + N + be + very + Adj."],
      ["我家有一頭豬和兩頭羊。", null, "Nhà tôi có một con heo và hai con dê.", "My home has one pig and two goats.", "Hãy kể hai con vật trong nhà, nhớ dùng đúng lượng từ.", "S + 有 + Num+M + N + 和 + Num+M + N。", "S + have + Num + N + and + Num + N."],
      ["魚在河裡。", null, "Cá ở dưới sông.", "The fish is in the river.", "Hãy nói một con vật ở đâu bằng 在.", "N + 在 + Place。", "N + be + in + Place."],
      ["路上有一條蛇。", null, "Trên đường có một con rắn.", "There is a snake on the road.", "Hãy nói trên đường có gì, nhớ lượng từ 條.", "Place + 有 + Num+M + N。", "There + be + N + Place."],
      ["床上有一隻貓。", null, "Trên giường có một con mèo.", "There is a cat on the bed.", "Hãy nói trên giường hoặc trên bàn có con vật gì.", "Place + 有 + Num+M + N。", "There + be + N + Place."],
      ["我有一隻狗，也有一隻貓。", null, "Tôi có một con chó, cũng có một con mèo.", "I have a dog and also a cat.", "Hãy kể hai con vật bạn có, nối bằng 也.", "S + 有 + Num+M + N， + 也 + 有 + Num+M + N。", "S + have + N + and + also + N."],
      ["牛和羊都是動物。", null, "Bò và dê đều là động vật.", "Cows and goats are both animals.", "Hãy dùng 和 và 都 để nói về hai con vật khác.", "N + 和 + N + 都是 + N。", "N + and + N + be + both + N."],
    ],
  },
  {
    id: "things_numbers",
    prefix: "object",
    pool: "thinking",
    title: { en: "Things, places and big numbers", vi: "Đồ vật, nơi chốn và số lớn" },
    items: [
      ["有，河內有一條河。", null, "Có, Hà Nội có một con sông.", "Yes, Hanoi has a river.", "Hãy nói một thành phố có con sông nào đó.", "有， + Place + 有 + Num+M + N。", "Yes, + Place + have + N."],
      ["有，我家有一把刀。", null, "Có, nhà tôi có một con dao.", "Yes, my home has a knife.", "Hãy kể một vật có tay cầm trong nhà, dùng 把.", "有， + S + 有 + Num+M + N。", "Yes, + S + have + N."],
      ["這件事情我不知道。", null, "Việc này tôi không biết.", "I do not know about this matter.", "Hãy đổi việc rồi nói bạn không biết về nó.", "這 + 件 + N + S + 不知道。", "S + do + not + know + about + N."],
      ["十個十萬是一百萬。", null, "Mười lần mười vạn là một triệu.", "Ten times one hundred thousand is one million.", "Hãy đọc mười lần một triệu bằng đơn vị lớn hơn.", "Num + 個 + Num + 是 + Num。", "Num + times + Num + be + Num."],
      ["一億是一百個一百萬。", null, "Một trăm triệu là một trăm lần một triệu.", "One hundred million is one hundred times one million.", "Hãy nói một nghìn vạn bằng bao nhiêu lần một trăm vạn.", "Num + 是 + Num + 個 + Num。", "Num + be + Num + times + Num."],
      ["我家前面有一條河。", null, "Phía trước nhà tôi có một con sông.", "There is a river in front of my home.", "Hãy tả phía trước nhà bạn có gì, nhớ lượng từ.", "Place + 有 + Num+M + N。", "There + be + N + Place."],
      ["一千萬是一百個十萬。", null, "Một nghìn vạn là một trăm lần mười vạn.", "Ten million is one hundred times one hundred thousand.", "Hãy nói một triệu bằng bao nhiêu lần mười vạn.", "Num + 是 + Num + 個 + Num。", "Num + be + Num + times + Num."],
      ["這本書有一百張紙。", null, "Quyển sách này có một trăm tờ giấy.", "This book has one hundred sheets of paper.", "Hãy đổi số tờ giấy rồi nói lại, nhớ dùng 張.", "這 + 本 + N + 有 + Num+M + N。", "This + N + have + Num + N."],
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
    const phrases = category.items.flatMap((item, index) => (item ? [makePhrase(category, item, index)] : []));
    writeFileSync(join(dir, `${category.id}.json`), `${JSON.stringify(phrases, null, 2)}\n`, "utf8");
  }
}

const idOf = (category, index) => `${category.prefix}_${String(index + 1).padStart(3, "0")}`;

function questionOf(id) {
  const question = questions[id];
  if (!question) throw new Error(`${id} has no question in curriculum_questions.mjs`);
  return question;
}

// A blank may only be a whole unit of meaning: it never starts or ends inside one of these words.
const WORDS = [
  "老師", "同學", "大家", "你們", "我們", "你好", "謝謝", "客氣", "不客氣", "對不起", "沒關係", "再見", "前面", "學生", "醫生",
  "護士", "工程師", "越南", "中國", "臺灣", "美國", "英國", "什麼", "中文", "辭典", "報紙", "沒有", "不是", "生日",
  "電話", "號碼", "今天", "先生", "太太", "桌子", "椅子", "衣服", "媽媽", "爸爸", "哥哥", "姐姐", "弟弟", "妹妹",
  "小安", "小明", "小麗", "大衛", "瑪麗", "阮文日", "王小明", "河內", "朋友", "可是", "很多", "男生",
  "小姐", "知道", "事情", "星期", "阿南", "而是", "是不是", "十萬", "百萬", "千萬",
];

const count = (text, part) => text.split(part).length - 1;

function checkChunk(id, sentence, chunk, chinese) {
  const fail = (why) => {
    throw new Error(`${id}: blank '${chunk}' ${why} in '${sentence}'`);
  };
  if (count(sentence, chunk) !== 1) fail("is not exactly once");
  const from = sentence.indexOf(chunk);
  const to = from + chunk.length;
  if (chinese) {
    const han = (text) => [...text].filter((ch) => /\p{Script=Han}/u.test(ch)).length;
    if (han(chunk) < 2 || han(chunk) >= han(sentence)) fail("is a single character or the whole sentence");
    for (const word of WORDS) {
      for (let at = sentence.indexOf(word); at >= 0; at = sentence.indexOf(word, at + 1)) {
        const end = at + word.length;
        if ((from > at && from < end) || (to > at && to < end)) fail(`cuts the word '${word}'`);
      }
    }
  } else {
    if (chunk.split(" ").length < 2 || chunk.split(" ").length >= sentence.split(" ").length) fail("is a single word or the whole sentence");
    if (/[A-Za-z']/.test(sentence[from - 1] ?? "") || /[A-Za-z']/.test(sentence[to] ?? "")) fail("cuts a word");
  }
}

writeLanguage("zh-Hant-TW", (category, [zh, reading, vi, , note, formula], index) => {
  const id = idOf(category, index);
  const { lead, d, c } = questionOf(id);
  checkChunk(id, zh, c[0], true);
  // The hand-written readings of the sentences double as a check of the pinyin table.
  const derived = pinyin(zh);
  if (reading && derived.toLowerCase() !== reading.toLowerCase()) console.warn(`${id}: written '${reading}', derived '${derived}'`);
  return {
    id,
    level: "A1",
    frequency: index < 4 ? 5 : 4,
    text: { "zh-Hant-TW": zh, vi },
    reading: { "zh-Hant-TW": reading ?? derived },
    note: { vi: note },
    grammar: { "zh-Hant-TW": formula ?? chineseGrammar(zh) },
    leadIn: { "zh-Hant-TW": lead[0], vi: lead[1] },
    leadInReading: { "zh-Hant-TW": pinyin(lead[0]) },
    distractors: { "zh-Hant-TW": d },
    distractorReadings: { "zh-Hant-TW": d.map(pinyin) },
    cloze: { "zh-Hant-TW": c },
  };
});

writeLanguage("en-US", (category, [, , vi, en, note, , formula], index) => {
  const id = idOf(category, index);
  const { lead, e, ec } = questionOf(id);
  checkChunk(id, en, ec[0], false);
  return {
    id,
    level: "A1",
    frequency: index < 4 ? 5 : 4,
    text: { "en-US": en, vi },
    note: { vi: note },
    grammar: { "en-US": formula ?? englishGrammar(category.id) },
    leadIn: { "en-US": lead[2], vi: lead[1] },
    distractors: { "en-US": e },
    cloze: { "en-US": ec },
  };
});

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

console.log(`Generated ${categories.reduce((sum, category) => sum + category.items.filter(Boolean).length, 0)} beginner items in ${categories.length} categories.`);

// The rules of docs/CHINESE_CONTENT_RULES.md: a new lesson that breaks one fails the generation.
if (!checkLessons()) process.exitCode = 1;
