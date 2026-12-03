import { mkdirSync, readdirSync, readFileSync, unlinkSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { pinyin } from "./pinyin.mjs";
import { vocabularyReference } from "./vocabulary_reference.mjs";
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
    shortTitle: { en: "Things" },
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
      ["媽媽有七件衣服。", "Mā ma yǒu qī jiàn yī fú.", "Mẹ có bảy món quần áo.", "Mother has seven pieces of clothing.", "Hãy nói bạn có bao nhiêu món quần áo."],
      ["妹妹有八隻狗。", "Mèi mei yǒu bā zhī gǒu.", "Em gái có tám con chó.", "My younger sister has eight dogs.", "Hãy đổi chủ ngữ và con vật rồi nói lại."],
      ["老師有九把椅子。", "Lǎo shī yǒu jiǔ bǎ yǐ zi.", "Giáo viên có chín cái ghế.", "The teacher has nine chairs.", "Hãy nhìn một căn phòng và thay bằng số hợp lý hơn."],
      ["王老師有十個學生。", "Wáng lǎo shī yǒu shí gè xué shēng.", "Thầy/cô Vương có mười học sinh.", "Teacher Wang has ten students.", "Hãy đổi mười thành số học sinh trong một nhóm bạn biết."],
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
      ["這個號碼是三一五。", "Zhè gè hào mǎ shì sān yī wǔ.", "Số này là 315.", "This number is three one five.", "Hãy tự nghĩ một số có ba chữ số rồi đọc từng số."],
      ["平年有三百六十五天。", "Píng nián yǒu sān bǎi liù shí wǔ tiān.", "Một năm không nhuận có 365 ngày.", "A common year has three hundred sixty-five days.", "Hãy tách số 365 thành trăm, chục và đơn vị rồi đọc lại."],
      ["二零二六年有三百六十五天。", "Èr líng èr liù nián yǒu sān bǎi liù shí wǔ tiān.", "Năm 2026 có 365 ngày.", "The year 2026 has three hundred sixty-five days.", "Hãy đổi năm bằng năm hiện tại và đọc từng chữ số."],
      ["我的電話號碼是零九一二、三四五、六七八。", null, "Số điện thoại của tôi là 0912 345 678.", "My phone number is 0912 345 678.", "Hãy đọc số điện thoại theo từng chữ số, ngắt sau mỗi cụm.", "S + 的 + 電話號碼 + 是 + Num。", "S + phone + number + be + Num."],
    ],
  },
  {
    id: "measure_words",
    prefix: "measure",
    pool: "application",
    title: { en: "Measure words", vi: "Lượng từ trong đời sống" },
    items: [
      ["這位先生是醫生。", "Zhè wèi xiān shēng shì yī shēng.", "Người đàn ông này là bác sĩ.", "This gentleman is a doctor.", "Hãy thay bác sĩ bằng một nghề khác."],
      ["那位太太是老師。", "Nà wèi tài tai shì lǎo shī.", "Người phụ nữ kia là giáo viên.", "That lady is a teacher.", "Hãy đổi 那 thành 這 và nói lại."],
      ["這個學生是小安。", "Zhè gè xué shēng shì xiǎo ān.", "Học sinh này là Tiểu An.", "This student is Xiao An.", "Hãy dùng tên một người thật thay cho Tiểu An."],
      ["這本書是我的。", "Zhè běn shū shì wǒ de.", "Quyển sách này là của tôi.", "This book belongs to me.", "Hãy chỉ vào một đồ vật của bạn và nói câu tương ứng."],
      ["那張紙是老師的。", "Nà zhāng zhǐ shì lǎo shī de.", "Tờ giấy kia là của giáo viên.", "That sheet of paper belongs to the teacher.", "Hãy đổi giấy thành một đồ vật phẳng khác trong bài."],
      ["這把刀是媽媽的。", "Zhè bǎ dāo shì mā ma de.", "Con dao này là của mẹ.", "This knife belongs to Mother.", "Hãy thay chủ sở hữu và giữ đúng lượng từ."],
      ["那張桌子是小明的。", "Nà zhāng zhuō zi shì xiǎo míng de.", "Cái bàn kia là của Tiểu Minh.", "That table belongs to Xiaoming.", "Hãy đổi bàn thành giấy và nói lại với 張."],
      ["這把椅子是妹妹的。", "Zhè bǎ yǐ zi shì mèi mei de.", "Cái ghế này là của em gái.", "This chair belongs to my younger sister.", "Hãy đổi em gái thành một người thân khác."],
      ["這件衣服是哥哥的。", "Zhè jiàn yī fú shì gē ge de.", "Món quần áo này là của anh trai.", "This piece of clothing belongs to my older brother.", "Hãy nói về một chiếc áo thật của bạn."],
      ["在河內，我看到七條河。", "Zài hé nèi, wǒ kàn dào qī tiáo hé.", "Ở Hà Nội, tôi thấy bảy con sông.", "I saw seven rivers in Hanoi.", "Hãy thay địa điểm và số lượng để tạo một câu mới.", "在 + Place， + S + 看到 + Num + 條 + 河。", "S + saw + Num + N + in + Place."],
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
      ["這不是報紙，而是中文書。", null, "Đây không phải báo mà là sách tiếng Trung.", "This is not a newspaper but a Chinese book.", "Hãy đính chính tên một đồ vật với 不是 và 而是.", "這 + 不是 + N， + 而是 + N。", "This + be + not + N + but + N."],
    ],
  },
  {
    id: "large_numbers",
    prefix: "num",
    pool: "thinking",
    title: { en: "Large numbers", vi: "Số lớn" },
    items: [
      ["也可以說一百二。", null, "Cũng có thể nói gọn là “một trăm hai”.", "You can also say one twenty.", "Hãy nói gọn số ba nghìn năm trăm theo cách tương tự.", "也 + 可以 + 說 + Num。", "S + can + also + say + Num."],
      ["我們學校有兩千個學生。", null, "Trường chúng tôi có hai nghìn học sinh.", "Our school has two thousand students.", "Hãy đoán số học sinh của một trường bạn biết rồi nói lại.", "S + 有 + Num+M + N。", "S + have + Num + N."],
      ["我家有三百零七本書。", null, "Nhà tôi có ba trăm linh bảy quyển sách.", "My home has three hundred and seven books.", "Hãy đọc một số có chữ số không ở giữa, chỉ đọc một lần 零.", "S + 有 + 三百零七 + M + N。", "S + have + Num + N."],
      ["我們學校有一千兩百個學生。", null, "Trường chúng tôi có một nghìn hai trăm học sinh.", "Our school has one thousand two hundred students.", "Hãy đọc 1200 và 2200 theo cách này.", "S + 有 + 一千兩百 + M + N。", "S + have + Num + N."],
      ["我家有一百一十本書。", null, "Nhà tôi có một trăm mười quyển sách.", "My home has one hundred and ten books.", "Hãy đọc 210 và 310, nhớ đọc đủ chữ 一 trước 十.", "S + 有 + 一百一十 + M + N。", "S + have + Num + N."],
      ["越南有一億人。", null, "Việt Nam có một trăm triệu người.", "Vietnam has one hundred million people.", "Hãy đọc số dân của một nước bằng đơn vị 億.", "S + 有 + Num+M + N。", "S + have + Num + N."],
      ["臺灣有兩千三百萬人。", null, "Đài Loan có hai mươi ba triệu người.", "Taiwan has twenty-three million people.", "Hãy đọc 兩千三百萬 theo từng đơn vị: nghìn, trăm, vạn.", "S + 有 + Num+M + N。", "S + have + Num + N."],
      ["我有一百零二張紙。", null, "Tôi có một trăm linh hai tờ giấy.", "I have one hundred and two sheets of paper.", "Hãy đọc 102, sau đó đổi số tờ giấy.", "S + 有 + Num+M + N。", "S + have + Num + N."],
      ["也可以說三千五。", null, "Cũng có thể nói gọn là ba nghìn rưỡi.", "You can also say thirty-five hundred.", "Hãy đọc 3500 theo dạng đầy đủ rồi đọc rút gọn.", "也 + 可以 + 說 + Num。", "S + can + also + say + Num."],
      ["一千萬不是一億。", null, "Mười triệu không phải một trăm triệu.", "Ten million is not one hundred million.", "Hãy đọc 10.000.000 và 100.000.000 thành hai số riêng.", "Num + 不是 + Num。", "Num + be + not + Num."],
    ],
  },
  {
    id: "more_words",
    prefix: "word",
    pool: "reflex",
    title: { en: "More everyday words", vi: "Từ bổ sung" },
    items: [
      ["那位是王小姐。", null, "Người kia là cô Vương.", "That lady is Miss Wang.", "Hãy giới thiệu một người phụ nữ trẻ bằng họ của người đó.", "那 + 位 + 是 + N。", "N + be + Miss + N."],
      ["那是我朋友阿南。", null, "Đó là bạn của tôi, A Nam.", "That is my friend A Nan.", "Hãy giới thiệu một người bạn bằng tên thân mật.", "那 + 是 + 我 + 朋友 + N。", "S + be + my + friend + N."],
      ["對不起，我不知道。", null, "Xin lỗi, tôi không biết.", "Sorry, I do not know.", "Hãy trả lời một câu hỏi mà bạn chưa biết đáp án.", "S + 不 + 知道。", "S + do + not + know."],
      ["我家有一張床。", null, "Nhà tôi có một cái giường.", "My home has one bed.", "Hãy kể một đồ đạc khác trong nhà cùng lượng từ của nó.", "S + 有 + Num+M + N。", "S + have + Num + N."],
      ["前面是一條路。", null, "Phía trước là một con đường.", "There is a road ahead.", "Hãy nói phía trước bạn đang có gì.", "Place + 是 + Num+M + N。", "There + be + N + Place."],
      ["我有一件事情要問你。", null, "Tôi có một việc muốn hỏi bạn.", "I have something to ask you.", "Hãy mở lời hỏi một người bạn bằng câu này.", "S + 有 + Num+M + N + 要 + V + O。", "S + have + O + to + V + O."],
      ["這是第二課。", null, "Đây là bài thứ hai.", "This is the second lesson.", "Hãy nói số thứ tự của bài bạn sẽ học tiếp theo.", "這 + 是 + 第 + Num + 課。", "This + be + N."],
      ["今天是星期二。", null, "Hôm nay là thứ Ba.", "It is Tuesday today.", "Hãy nói hôm nay và ngày mai là thứ mấy.", "Time + 是 + 星期 + Num。", "It + be + N + today."],
      ["那頭羊不是我的。", null, "Con dê kia không phải của tôi.", "That goat is not mine.", "Hãy nói một con vật không phải của bạn.", "那 + Num+M + N + 不是 + S + 的。", "That + N + be + not + mine."],
      ["我家沒有魚。", null, "Nhà tôi không nuôi cá.", "We do not keep fish at home.", "Hãy dùng 沒有 để nói nhà bạn không nuôi con vật nào.", "S + 家 + 沒有 + N。", "S + do + not + keep + N + at + home."],
    ],
  },
  {
    id: "titles_family",
    prefix: "title",
    pool: "reflex",
    title: { en: "Titles and family", vi: "Xưng hô và người thân" },
    items: [
      ["王先生是我的老師。", null, "Ông Vương là thầy giáo của tôi.", "Mr. Wang is my teacher.", "Hãy thay họ Vương bằng họ một người thầy cô của bạn.", "N + 先生 + 是 + 我的 + N。", "Mr. + N + be + my + N."],
      ["王太太不是老師，是醫生。", null, "Bà Vương không phải giáo viên mà là bác sĩ.", "Mrs. Wang is not a teacher, but she is a doctor.", "Hãy đổi họ và hai nghề rồi nói lại.", "N + 太太 + 不是 + N， + 是 + N。", "Mrs. + N + be + not + N, + she + be + N."],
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
    id: "things_numbers",
    prefix: "object",
    pool: "thinking",
    title: { en: "Things, places and big numbers", vi: "Đồ vật, nơi chốn và số lớn" },
    items: [
      ["有，我家有一把刀。", null, "Có, nhà tôi có một con dao.", "Yes, my home has a knife.", "Hãy kể một vật có tay cầm trong nhà, dùng 把.", "有， + S + 有 + Num+M + N。", "Yes, + S + have + N."],
      ["這件事情我不知道。", null, "Việc này tôi không biết.", "I do not know about this matter.", "Hãy đổi việc rồi nói bạn không biết về nó.", "這 + 件 + N + S + 不知道。", "S + do + not + know + about + N."],
      ["我家前面有一條河。", null, "Phía trước nhà tôi có một con sông.", "There is a river in front of my home.", "Hãy tả phía trước nhà bạn có gì, nhớ lượng từ.", "Place + 有 + Num+M + N。", "There + be + N + Place."],
      ["這本書有一百張紙。", null, "Quyển sách này có một trăm tờ giấy.", "This book has one hundred sheets of paper.", "Hãy đổi số tờ giấy rồi nói lại, nhớ dùng 張.", "這 + 本 + N + 有 + Num+M + N。", "This + N + have + Num + N."],
      ["我們學校有三百位老師。", null, "Trường chúng tôi có ba trăm giáo viên.", "Our school has three hundred teachers.", "Hãy đọc số giáo viên bằng 位, không dùng 個.", "S + 有 + Num+M + N。", "S + have + Num + N."],
      ["那個學校有五千零二個學生。", null, "Trường kia có năm nghìn lẻ hai học sinh.", "That school has five thousand and two students.", "Hãy đọc 5002 và nhớ chỉ đọc một chữ 零.", "那 + M + N + 有 + Num+M + N。", "That + N + have + Num + N."],
      ["我有一百一十二張紙。", null, "Tôi có một trăm mười hai tờ giấy.", "I have one hundred and twelve sheets of paper.", "Hãy đọc 112, giữ cả chữ 一 trước 十.", "S + 有 + Num+M + N。", "S + have + Num + N."],
      ["我家有兩百一十五本書。", null, "Nhà tôi có hai trăm mười lăm quyển sách.", "I have two hundred and fifteen books at home.", "Hãy nói số sách ở nhà bạn và nhớ dùng 本.", "S + 家 + 有 + Num+M + N。", "S + have + Num + N + at + home."],
      ["我有三百五張紙。", null, "Tôi có ba trăm năm mươi tờ giấy.", "I have three hundred and fifty sheets of paper.", "Hãy nói 350 với đầy đủ đơn vị rồi đọc gọn.", "S + 有 + Num+M + N。", "S + have + Num + N."],
      ["十萬有五個零。", null, "Một trăm nghìn có năm chữ số 0.", "One hundred thousand has five zeros.", "Hãy nói số chữ số 0 trong 10.000 và 100.000.", "Num + 有 + Num+M + 零。", "Num + have + Num + N."],
    ],
  },
  {
    id: "adjective_degree",
    prefix: "adj",
    pool: "application",
    title: { en: "Adjective sentences", vi: "Câu tính từ và mức độ" },
    items: [
      ["這本書很新。", null, "Quyển sách này rất mới.", "This book is very new.", "Hãy đổi quyển sách thành một đồ vật khác rồi nói lại.", "S + 很 + Adj。", "S + be + very + Adj."],
      ["那兩位小姐非常漂亮。", null, "Hai cô kia vô cùng xinh đẹp.", "Those two ladies are very beautiful.", "Hãy dùng 非常 để khen hai người khác.", "那 + Num+M + N + 非常 + Adj。", "Those + Num + N + be + very + Adj."],
      ["這件衣服太漂亮了！", null, "Chiếc áo này đẹp quá!", "This piece of clothing is so pretty!", "Hãy khen một món đồ bạn thích bằng 太 và 了.", "S + 太 + Adj + 了！", "S + be + so + Adj!"],
      ["這張床有點舊。", null, "Cái giường này hơi cũ.", "This bed is a little old.", "Hãy dùng 有點 để nói một thứ hơi chưa vừa ý.", "S + 有點 + Adj。", "S + be + a little + Adj."],
      ["那張桌子不大，其實很小。", null, "Cái bàn kia không to, thật ra rất nhỏ.", "That table isn't big. It's actually quite small.", "Hãy đính chính một nhận xét về kích thước bằng 其實.", "那 + M + N + 不 + Adj， + 其實 + 很 + Adj。", "That + N + isn't + Adj. + It + be + actually + quite + Adj."],
      ["我覺得中文不難，很容易。", null, "Tôi thấy tiếng Trung không khó, rất dễ.", "I think Chinese is easy, not hard.", "Hãy nói một môn học dễ hay khó bằng 我覺得.", "S + 覺得 + N + 不 + Adj， + 很 + Adj。", "S + think + O + be + Adj, + not + Adj."],
      ["這個人不太好。", null, "Người này không tốt lắm.", "This person is not too good.", "Hãy dùng 不太 để nói nhẹ một điều chưa tốt.", "S + 不太 + Adj。", "S + be + not + too + Adj."],
      ["他很不開心。", null, "Anh ấy rất không vui.", "He is very unhappy.", "Hãy dùng 很不 để nói mức độ cao hơn 不太.", "S + 很 + 不 + Adj。", "S + be + very + unhappy."],
      ["小明很聰明，也很認真。", null, "Tiểu Minh rất thông minh, cũng rất chăm chỉ.", "Xiaoming is very smart and also very hardworking.", "Hãy dùng 也 để khen thêm một điểm tốt nữa.", "S + 很 + Adj， + 也 + 很 + Adj。", "S + be + very + Adj + and + also + very + Adj."],
    ],
  },
  {
    id: "adjective_questions",
    prefix: "adjq",
    pool: "application",
    title: { en: "Adjective questions", vi: "Câu hỏi với tính từ" },
    items: [
      ["這件衣服漂亮嗎？", null, "Chiếc áo này có đẹp không?", "Is this piece of clothing pretty?", "Hãy hỏi về một món đồ khác bằng 嗎.", "S + Adj + 嗎？", "Be + S + Adj?"],
      ["好久不見，你好嗎？", null, "Lâu quá không gặp, bạn khỏe không?", "Long time no see, how are you?", "Hãy hỏi thăm một người bạn lâu ngày mới gặp.", "好久不見， + S + 好 + 嗎？", "Long time no see, + how + be + S?"],
      ["這件衣服漂亮不漂亮？", null, "Cái áo này đẹp hay không đẹp?", "Is this piece of clothing good-looking?", "Hãy hỏi lại bằng cách lặp tính từ có 不 ở giữa.", "S + Adj + 不 + Adj？", "Be + S + Adj?"],
      ["你今天忙不忙？", null, "Hôm nay bạn có bận không?", "Are you busy today?", "Hãy hỏi một người bạn có bận không bằng dạng 不.", "S + Adj + 不 + Adj？", "Be + S + Adj?"],
      ["阮同學怎麼樣？", null, "Bạn Nguyễn thế nào?", "How is Classmate Ruan?", "Hãy dùng 怎麼樣 để hỏi về một người bạn.", "S + 怎麼樣？", "How + be + S?"],
      ["這件衣服怎麼樣？", null, "Chiếc áo này thế nào?", "How is this piece of clothing?", "Hãy hỏi về một món đồ bạn định mua.", "S + 怎麼樣？", "How + be + S?"],
      ["我很好，你呢？", null, "Tôi rất khỏe, còn bạn?", "I am very well, and you?", "Hãy dùng 呢 để hỏi lại người đối diện.", "S + 很 + Adj， + 你呢？", "S + be + very + Adj, + and + you?"],
      ["這是什麼樣的書？", null, "Đây là loại sách thế nào?", "What kind of book is this?", "Hãy dùng 什麼樣 để hỏi về loại của một đồ vật.", "這 + 是 + 什麼樣 + 的 + N？", "What + kind + of + N + be + this?"],
      ["學中文難不難？", null, "Học tiếng Trung có khó không?", "Is learning Chinese difficult?", "Hãy hỏi về một môn học bạn đang học.", "S + Adj + 不 + Adj？", "Be + S + Adj?"],
    ],
  },
  {
    id: "room_and_things",
    prefix: "room",
    pool: "application",
    title: { en: "Room and things", vi: "Căn phòng và đồ đạc" },
    items: [
      ["這個房間很漂亮，窗戶很大。", null, "Căn phòng này rất đẹp, cửa sổ rất to.", "This room is very pretty, and the window is very big.", "Hãy tả phòng của bạn bằng hai vế, mỗi vế có 很.", "S + 很 + Adj， + S + 很 + Adj。", "S + be + very + Adj, + and + S + be + very + Adj."],
      ["我覺得這張床太舊了。", null, "Tôi thấy cái giường này cũ quá.", "I think this bed is too old.", "Hãy nói bạn thấy một đồ vật thế nào bằng 覺得.", "S + 覺得 + S + 太 + Adj + 了。", "S + think + S + be + too + Adj."],
      ["床有點舊，但很好睡。", null, "Giường hơi cũ, nhưng nằm ngủ rất thoải mái.", "The bed is a little old, but it's comfortable to sleep in.", "Hãy nêu một điểm chưa vừa ý rồi thêm một điểm tốt với 但.", "N + 有點 + Adj， + 但 + 很好 + V。", "The + N + be + a + little + Adj, + but + it + be + Adj + to + V + in."],
      ["有，衣櫃非常大。", null, "Có, tủ quần áo vô cùng to.", "Yes, the closet is very big.", "Hãy trả lời có và tả đồ đạc trong phòng bạn.", "有， + N + 非常 + Adj。", "Yes, + the + N + be + very + Adj."],
      ["我的電腦很新，但冷氣有點舊。", null, "Máy tính của tôi rất mới nhưng máy lạnh hơi cũ.", "My computer is very new, but the air conditioner is a little old.", "Hãy so sánh hai đồ đạc của bạn bằng 但.", "N + 很 + Adj， + 但 + N + 有點 + Adj。", "N + be + very + Adj, + but + N + be + a little + Adj."],
      ["這臺電視好大，可是太舊了。", null, "Cái tivi này to quá, nhưng cũ quá.", "This TV is very big, but too old.", "Hãy nói một ưu điểm và một khuyết điểm của đồ dùng bạn có.", "S + 好 + Adj， + 可是 + 太 + Adj + 了。", "S + be + very + Adj, + but + too + Adj."],
      ["這件太小了，那件太長了。", null, "Cái này nhỏ quá, cái kia dài quá.", "This one is too small, and that one is too long.", "Hãy chê hai món đồ bằng hai lần 太 và 了.", "這 + M + 太 + Adj + 了， + 那 + M + 太 + Adj + 了。", "This + one + be + too + Adj, + and + that + one + be + too + Adj."],
      ["人太多，醫生都太忙了。", null, "Đông người quá, các bác sĩ đều bận quá.", "There are too many people and the doctors are all too busy.", "Hãy dùng 太 để nói về một nơi đông người.", "N + 太 + 多， + N + 都 + 太 + Adj + 了。", "There + be + too + many + N + and + the + N + be + all + too + Adj."],
      ["我有兩隻貓，它們都很可愛。", null, "Tôi có hai con mèo, chúng đều rất dễ thương.", "I have two cats, and they are all very cute.", "Hãy khen vật nuôi của bạn bằng 都 và 很.", "S + 有 + Num+M + N， + 它們 + 都 + 很 + Adj。", "S + have + Num + N, + and + they + be + all + very + Adj."],
    ],
  },
  {
    id: "meeting_people",
    prefix: "meet",
    pool: "reflex",
    title: { en: "Meeting people", vi: "Làm quen và tả người" },
    items: [
      ["你好，很高興認識你！", null, "Chào bạn, rất vui được làm quen!", "Hello, I am very glad to meet you!", "Hãy chào một người mới quen bằng 很高興認識你.", "你好， + 很 + 高興 + 認識 + 你！", "Hello, + S + be + glad + to + meet + you!"],
      ["我叫瑪麗，你呢？", null, "Tôi tên là Mary, còn bạn?", "My name is Mary, and you?", "Hãy giới thiệu tên bạn rồi hỏi lại bằng 你呢.", "S + 叫 + N， + 你呢？", "My + name + be + N, + and + you?"],
      ["你今年幾歲了？", null, "Năm nay bạn mấy tuổi rồi?", "How old are you this year?", "Hãy hỏi tuổi một đứa trẻ bằng 幾歲.", "S + 今年 + 幾歲 + 了？", "How + old + be + S?"],
      ["我今年十歲了。", null, "Năm nay tôi mười tuổi rồi.", "I am ten years old this year.", "Hãy nói tuổi thật của bạn theo mẫu này.", "S + 今年 + Num + 歲 + 了。", "S + be + Num + years + old."],
      ["我家有四口人和一隻狗。", null, "Nhà tôi có bốn người và một con chó.", "My family has four people and a dog.", "Hãy kể gia đình bạn có mấy người và nuôi gì.", "S + 家 + 有 + Num + 口人 + 和 + Num+M + N。", "My + family + have + Num + people + and + Num + N."],
      ["她不是很高，頭髮很長。", null, "Cô ấy không cao lắm, tóc rất dài.", "She is not very tall, and her hair is very long.", "Hãy tả một người bằng 不是很 và 很.", "S + 不是 + 很 + Adj， + N + 很 + Adj。", "S + be + not + very + Adj, + and + her + N + be + very + Adj."],
      ["她穿紅色的衣服。", null, "Cô bé mặc áo màu đỏ.", "She is wearing red clothes.", "Hãy nói một người bạn thường mặc màu gì.", "S + 穿 + Adj + 的 + 衣服。", "S + wear + Adj + clothes."],
      ["這是牛奶，你們喝吧，別客氣！", null, "Đây là sữa bò, các cháu uống đi, đừng khách sáo!", "This is milk, please drink it, do not be shy!", "Hãy mời khách dùng đồ uống bằng 別客氣.", "這 + 是 + N， + 你們 + 喝吧， + 別客氣！", "This + be + N, + please + drink, + do + not + be + shy!"],
      ["不好意思，請問您今年多大了？", null, "Xin lỗi, xin hỏi năm nay bác bao nhiêu tuổi rồi?", "Excuse me, how old are you this year?", "Hãy hỏi tuổi một người lớn một cách lịch sự.", "不好意思，請問 + 您 + 多大 + 了？", "Excuse + me, + how + old + be + you?"],
    ],
  },
  {
    id: "verb_sentences",
    prefix: "verb",
    pool: "application",
    title: { en: "Verb sentences", vi: "Câu động từ vị ngữ" },
    items: [
      ["老師教中文。", null, "Thầy giáo dạy tiếng Trung.", "The teacher teaches Chinese.", "Hãy đổi người và môn học rồi nói lại.", "S + 教 + O。", "S + V + O."],
      ["我們學習中文。", null, "Chúng tôi học tiếng Trung.", "We are studying Chinese.", "Hãy nói bạn và bạn bè đang học môn gì.", "S + 學習 + O。", "S + V + O."],
      ["我很愛越南。", null, "Tôi rất yêu Việt Nam.", "I really love Vietnam.", "Hãy thay Việt Nam bằng nơi bạn yêu thích.", "S + 很 + 愛 + O。", "S + really + love + O."],
      ["爸爸不喜歡狗。", null, "Bố không thích chó.", "Dad does not like dogs.", "Hãy phủ định bằng 不 với một người thân và một con vật khác.", "S + 不 + V + O。", "S + do + not + V + O."],
      ["小蘭今天不上課。", null, "Hôm nay Tiểu Lan không đi học.", "Xiaolan does not have class today.", "Hãy nói hôm nay ai không đi học.", "S + 今天 + 不 + V。", "S + do + not + V + today."],
      ["他沒去學校。", null, "Anh ấy đã không đến trường.", "He did not go to school.", "Hãy dùng 沒 để kể một việc đã không xảy ra.", "S + 沒 + V + O。", "S + did + not + V + O."],
      ["昨天我沒睡覺。", null, "Hôm qua tôi đã không ngủ.", "I did not sleep yesterday.", "Hãy kể một việc hôm qua bạn đã không làm.", "Time + S + 沒 + V。", "S + did + not + V + Time."],
      ["小明看電視，小王讀書。", null, "Tiểu Minh xem tivi, Tiểu Vương học bài.", "Xiaoming watches TV, and Xiaowang studies.", "Hãy nói hai người đang làm hai việc khác nhau.", "S + 看 + O， + S + 讀書。", "S + V + O, + and + S + V."],
      ["姐姐買衣服，妹妹去學校。", null, "Chị mua quần áo, em gái đi học.", "Older sister buys clothes, and younger sister goes to school.", "Hãy nói hai chị em làm hai việc khác nhau.", "S + 買 + O， + S + 去 + O。", "S + V + O, + and + S + V + O."],
    ],
  },
  {
    id: "verb_questions",
    prefix: "verbq",
    pool: "application",
    title: { en: "Verb questions", vi: "Câu hỏi với động từ" },
    items: [
      ["你明天去北京嗎？", null, "Ngày mai bạn đi Bắc Kinh à?", "Are you going to Beijing tomorrow?", "Hãy hỏi một người bạn ngày mai đi đâu bằng 嗎.", "S + Time + V + O + 嗎？", "Be + S + going + to + Place?"],
      ["你喝不喝茶？", null, "Bạn có uống trà không?", "Do you drink tea?", "Hãy hỏi mời một người uống trà bằng dạng động từ, 不, động từ.", "S + V + 不 + V + O？", "Do + S + V + O?"],
      ["你認識她嗎？", null, "Bạn có quen cô ấy không?", "Do you know her?", "Hãy hỏi một người bạn có quen một người khác không.", "S + V + O + 嗎？", "Do + S + V + O?"],
      ["你有沒有姐姐？", null, "Bạn có chị gái không?", "Do you have an older sister?", "Hãy hỏi một người bạn có anh chị em không bằng 有沒有.", "S + 有沒有 + O？", "Do + S + have + O?"],
      ["你喝茶還是咖啡？", null, "Bạn uống trà hay cà phê?", "Do you drink tea or coffee?", "Hãy hỏi một người chọn một trong hai thức uống bằng 還是.", "S + V + N + 還是 + N？", "Do + S + V + N + or + N?"],
      ["你去不去中國？", null, "Bạn có đi Trung Quốc không?", "Are you going to China?", "Hãy hỏi một người có đi một nơi nào đó không.", "S + V + 不 + V + O？", "Be + S + going + to + Place?"],
      ["你明天有空嗎？", null, "Ngày mai bạn có rảnh không?", "Are you free tomorrow?", "Hãy hỏi một người có rảnh vào cuối tuần không.", "S + Time + 有空 + 嗎？", "Be + S + free + Time?"],
      ["你們都去日本，是嗎？", null, "Các bạn đều đi Nhật Bản, phải không?", "You are all going to Japan, right?", "Hãy xác nhận lại một việc bằng 是嗎.", "S + 都 + V + O， + 是嗎？", "S + be + all + V + O, + right?"],
      ["你喜歡不喜歡這部電影？", null, "Bạn có thích bộ phim này không?", "Do you like this movie?", "Hãy hỏi cảm nhận về một bộ phim bằng 部.", "S + V + 不 + V + 這 + 部 + N？", "Do + S + like + this + N?"],
    ],
  },
  {
    id: "verb_phrases",
    prefix: "verbp",
    pool: "thinking",
    title: { en: "Objects, goals and places", vi: "Hai tân ngữ, liên động, ở đâu" },
    items: [
      ["他有錢，我沒錢。", null, "Anh ấy có tiền, tôi không có tiền.", "He has money, and I have no money.", "Hãy so sánh một thứ mình có và một thứ mình không có.", "S + 有 + O， + S + 沒 + O。", "S + have + O, + and + S + have + no + O."],
      ["我借給他一本書。", null, "Tôi cho anh ấy mượn một quyển sách.", "I'll lend him a book.", "Hãy cho một người bạn mượn thứ bạn có.", "S + 借給 + N + Num+M + O。", "S + lend + N + a + O."],
      ["我送她一本中文書。", null, "Tôi tặng cô ấy một quyển sách tiếng Trung.", "I'll give her a Chinese book.", "Hãy tặng một người bạn một món quà bằng 送.", "S + 送 + N + Num+M + O。", "S + give + N + a + O."],
      ["媽媽給我買了一件衣服。", null, "Mẹ đã mua cho tôi một chiếc áo.", "Mom bought me a shirt.", "Hãy nói ai đã mua món gì cho bạn bằng 給.", "S + 給 + O + 買 + 了 + Num+M + N。", "S + bought + O + a + N."],
      ["他去河內看王先生。", null, "Anh ấy đi Hà Nội thăm ông Vương.", "He will go to Hanoi to see Mr. Wang.", "Hãy kể một người đi đâu để làm gì.", "S + 去 + Place + V + O。", "S + go + to + Place + to + V + O."],
      ["她每天騎自行車去上班。", null, "Mỗi ngày cô ấy đạp xe đi làm.", "She rides a bicycle to work every day.", "Hãy nói bạn đi làm hoặc đi học bằng phương tiện gì.", "S + 每天 + V + O + 去 + V。", "S + V + O + to + work + every + day."],
      ["我爸爸在醫院工作。", null, "Bố tôi làm việc ở bệnh viện.", "My father works at a hospital.", "Hãy nói người thân của bạn làm việc ở đâu bằng 在.", "S + 在 + Place + V。", "S + V + at + Place."],
      ["我在看電影。", null, "Tôi đang xem phim.", "I am watching a movie.", "Hãy nói bây giờ bạn đang làm gì bằng 在.", "S + 在 + V + O。", "S + be + V-ing + O."],
      ["我給你看照片。", null, "Tôi cho bạn xem ảnh nhé.", "I'll show you the photos.", "Hãy mời ai đó xem ảnh, dùng 給 và 看.", "S + 給 + O + 看 + N。", "S + will + show + O + the + N."],
    ],
  },
  {
    id: "daily_life",
    prefix: "life",
    pool: "reflex",
    title: { en: "Daily life and phone calls", vi: "Đời sống và điện thoại" },
    items: [
      ["請問，您貴姓？", null, "Xin hỏi, ông họ gì ạ?", "Excuse me, what is your surname?", "Hãy hỏi họ của một người lớn tuổi một cách lịch sự.", "請問， + 您貴姓？", "Excuse + me, + what + be + your + surname?"],
      ["我姓阮，叫阮明越。", null, "Tôi họ Nguyễn, tên là Nguyễn Minh Việt.", "My surname is Ruan, and I am called Ruan Mingyue.", "Hãy nói họ và tên của bạn theo mẫu này.", "S + 姓 + N， + 叫 + N。", "My + surname + be + N, + and + I + be + called + N."],
      ["他每天走路去上班。", null, "Mỗi ngày ông ấy đi bộ đi làm.", "He walks to work every day.", "Hãy kể bố hoặc mẹ bạn đi làm bằng cách nào.", "S + 每天 + 走路去上班。", "S + walk + to + work + every + day."],
      ["下雨的時候，他搭公車。", null, "Khi trời mưa, anh ấy đi xe buýt.", "When it rains, he takes the bus.", "Hãy nói khi trời mưa bạn đi làm bằng gì.", "下雨 + 的 + 時候， + S + 搭 + N。", "When + it + rains, + S + takes + the + N."],
      ["週末，我喜歡跟朋友聊天。", null, "Cuối tuần tôi thích trò chuyện với bạn bè.", "On weekends, I like to chat with friends.", "Hãy nói cuối tuần bạn thích làm gì với bạn bè.", "S + 喜歡 + 跟 + N + V。", "S + like + to + V + with + N."],
      ["好啊，我今天晚上有空。", null, "Được đấy, tối nay tôi rảnh.", "Sure, I'm free tonight.", "Hãy nhận lời hẹn và nói khi nào bạn rảnh.", "好啊， + S + Time + 有空。", "Sure, + S + be + free + Time."],
      ["喂，我找瑪麗。", null, "Alô, tôi tìm Mary.", "Hello, I am looking for Mary.", "Hãy gọi điện và nói bạn tìm ai.", "喂， + S + 找 + O。", "Hello, + I + be + looking + for + O."],
      ["明天我們一起去吃飯，好嗎？", null, "Ngày mai chúng ta cùng đi ăn nhé?", "Shall we go eat together tomorrow?", "Hãy rủ một người bạn đi ăn bằng 好嗎.", "Time + S + 一起 + 去 + V + O， + 好嗎？", "Shall + we + go + V + together + Time?"],
    ],
  },
  {
    id: "ask_quantity",
    prefix: "qty",
    pool: "application",
    title: { en: "How many and how much", vi: "Hỏi số lượng: 幾 và 多少" },
    items: [
      ["你有幾個中國朋友？", null, "Bạn có mấy người bạn Trung Quốc?", "How many Chinese friends do you have?", "Hãy hỏi một người bạn có mấy người bạn nước ngoài.", "S + 有 + 幾 + M + N？", "How + many + N + do + S + have?"],
      ["我只認識一個。", null, "Tôi chỉ quen một người.", "I only know one.", "Hãy trả lời một câu hỏi số lượng bằng 只.", "S + 只 + V + Num+M。", "S + only + V + Num."],
      ["你要幾杯咖啡？", null, "Bạn muốn mấy ly cà phê?", "How many cups of coffee do you want?", "Hãy hỏi một người muốn mấy ly đồ uống.", "S + 要 + 幾 + 杯 + N？", "How + many + cups + of + N + do + S + want?"],
      ["你來北京多少年了？", null, "Bạn đến Bắc Kinh bao nhiêu năm rồi?", "How many years have you been in Beijing?", "Hãy hỏi một người ở một nơi đã bao lâu.", "S + 來 + Place + 多少 + 年 + 了？", "How + many + years + have + S + been + Place?"],
      ["這幾天我很累。", null, "Mấy ngày nay tôi rất mệt.", "I am very tired these days.", "Hãy dùng 這幾天 để nói về mấy ngày gần đây.", "這 + 幾 + N + S + 很 + Adj。", "S + be + very + Adj + these + days."],
      ["他認識十幾個中國朋友。", null, "Anh ấy quen mười mấy người bạn Trung Quốc.", "He knows a dozen or so Chinese friends.", "Hãy dùng 十幾 để nói một số lượng từ mười một đến mười chín.", "S + V + 十幾 + M + N。", "S + V + a + dozen + or + so + N."],
      ["請問，這個多少？", null, "Xin hỏi, cái này bao nhiêu?", "Excuse me, how much is this one?", "Hãy hỏi giá một món đồ đang cầm trên tay.", "請問， + 這個 + 多少？", "Excuse + me, + how + much + be + this + one?"],
      ["沒有多少人認識他。", null, "Không có bao nhiêu người biết anh ấy.", "Not many people know him.", "Hãy dùng 沒有多少 để nói là có rất ít.", "沒有 + 多少 + N + V + O。", "Not + many + N + V + O."],
      ["你一天喝幾杯水？", null, "Một ngày bạn uống mấy ly nước?", "How many glasses of water do you drink a day?", "Hãy hỏi một người uống bao nhiêu ly nước mỗi ngày.", "S + 一天 + V + 幾 + 杯 + N？", "How + many + glasses + of + N + do + S + V + a + day?"],
    ],
  },
  {
    id: "time_and_dates",
    prefix: "time",
    pool: "application",
    title: { en: "Time, dates and days", vi: "Giờ, ngày, thứ" },
    items: [
      ["現在是十點二十五分。", null, "Bây giờ là mười giờ hai mươi lăm phút.", "It is 10:25 now.", "Hãy đọc giờ hiện tại theo mẫu này.", "現在 + 是 + Num + 點 + Num + 分。", "It + be + Num + now."],
      ["今天是五月二十號。", null, "Hôm nay là ngày hai mươi tháng năm.", "Today is May 20th.", "Hãy nói hôm nay là ngày mấy bằng 號.", "Time + 是 + Num + 月 + Num + 號。", "Today + be + N + Num."],
      ["明天是星期五。", null, "Ngày mai là thứ Sáu.", "Tomorrow will be Friday.", "Hãy nói ngày mai là thứ mấy.", "Time + 是 + 星期 + Num。", "Tomorrow + be + Day."],
      ["我們幾點見？", null, "Mấy giờ chúng ta gặp nhau?", "What time shall we meet?", "Hãy hẹn giờ gặp một người bạn bằng 幾點.", "S + 幾點 + V？", "What + time + shall + S + V?"],
      ["我昨天晚上九點睡覺。", null, "Tối qua chín giờ tôi đi ngủ.", "I went to bed at nine last night.", "Hãy nói tối qua bạn ngủ lúc mấy giờ.", "S + Time + Num + 點 + V。", "S + V + at + Num + Time."],
      ["她每天早上八點半上班。", null, "Mỗi sáng tám giờ rưỡi cô ấy đi làm.", "She goes to work at 8:30 every morning.", "Hãy nói bạn bắt đầu làm việc hoặc học lúc mấy giờ.", "S + 每天 + 早上 + Num + 點半 + V。", "S + V + at + Time + every + morning."],
      ["現在差十分就九點了。", null, "Bây giờ còn mười phút nữa là chín giờ.", "It's ten to nine now.", "Hãy dùng 差十分 để nói một giờ còn thiếu mười phút.", "現在 + 差 + Num + 分 + 就 + Num + 點 + 了。", "It + be + Num + to + Num + now."],
      ["你什麼時候去中國？", null, "Khi nào bạn đi Trung Quốc?", "When are you going to China?", "Hãy hỏi một người khi nào làm một việc bằng 什麼時候.", "S + 什麼時候 + V + O？", "When + be + S + going + to + Place?"],
      ["後天是星期六。", null, "Ngày kia là thứ Bảy.", "The day after tomorrow is Saturday.", "Hãy nói ngày kia là thứ mấy.", "Time + 是 + 星期 + Num。", "The + day + after + tomorrow + be + Day."],
    ],
  },
  {
    id: "age_and_price",
    prefix: "cost",
    pool: "thinking",
    title: { en: "Age and price", vi: "Tuổi và giá cả" },
    items: [
      ["我弟弟今年十六歲了。", null, "Em trai tôi năm nay mười sáu tuổi.", "My younger brother is sixteen this year.", "Hãy nói tuổi của một người thân.", "S + 今年 + Num + 歲 + 了。", "S + be + Num + this + year."],
      ["我奶奶已經八十歲了。", null, "Bà nội tôi đã tám mươi tuổi rồi.", "My grandmother is already eighty.", "Hãy nói tuổi của người lớn tuổi trong nhà bằng 已經.", "S + 已經 + Num + 歲 + 了。", "S + be + already + Num."],
      ["請問，林先生多大年紀了？", null, "Xin hỏi, ông Lâm bao nhiêu tuổi rồi ạ?", "Excuse me, how old is Mr. Lin?", "Hãy hỏi tuổi một người lớn tuổi bằng 多大年紀.", "請問， + N + 多大年紀 + 了？", "Excuse + me, + how + old + be + N?"],
      ["這臺電視多少錢？", null, "Cái tivi này giá bao nhiêu?", "How much is this TV?", "Hãy hỏi giá một đồ điện bạn muốn mua.", "這 + 臺 + N + 多少錢？", "How + much + be + this + N?"],
      ["這臺電視八百九十九元。", null, "Cái tivi này giá 899 đô la Đài Loan.", "This TV costs 899 Taiwan dollars.", "Hãy đọc một giá tiền có ba chữ số.", "這 + 臺 + N + Num + 元。", "This + N + cost + Num + Taiwan + dollars."],
      ["蘋果一斤五十塊。", null, "Táo giá năm mươi đô la Đài Loan một cân Đài.", "Apples cost fifty Taiwan dollars per Taiwanese catty.", "Hãy nói giá một cân Đài, tương đương 600 g.", "N + 一斤 + Num + 塊。", "N + cost + Num + Taiwan + dollars + per + M."],
      ["這兩本辭典一共一千兩百塊。", null, "Hai quyển từ điển này giá tổng cộng một nghìn hai trăm đô la Đài Loan.", "These two dictionaries cost twelve hundred Taiwan dollars in total.", "Hãy nói tổng giá của hai món bằng 一共.", "這 + Num+M + N + 一共 + Num + 塊。", "These + Num + N + cost + Num + Taiwan + dollars + in + total."],
      ["那把椅子不貴，三十九元。", null, "Cái ghế kia không đắt, 39 đô la Đài Loan.", "That chair is not expensive, 39 Taiwan dollars.", "Hãy nói một món đồ không đắt và giá của nó.", "那 + 把 + N + 不貴， + Num + 元。", "That + N + be + not + expensive, + Num + Taiwan + dollars."],
      ["蘋果和西瓜總共十五元。", null, "Táo và dưa hấu tổng cộng 15 đô la Đài Loan.", "The apples and watermelon cost fifteen Taiwan dollars in total.", "Hãy nói tổng tiền của hai món bằng 總共.", "N + 和 + N + 總共 + Num + 元。", "N + and + N + cost + Num + Taiwan + dollars + in + total."],
    ],
  },
  {
    id: "daily_schedule",
    prefix: "sched",
    pool: "reflex",
    title: { en: "Daily schedule", vi: "Lịch sinh hoạt hằng ngày" },
    items: [
      ["明天中午你要不要跟我們一起吃飯？", null, "Trưa mai bạn có muốn ăn cơm cùng chúng tôi không?", "Tomorrow at noon, do you want to eat with us?", "Hãy mời một người cùng ăn bằng 一起.", "Time + S + 要不要 + 跟 + O + 一起 + V？", "Time, + do + S + want + to + V + with + O?"],
      ["我和妹妹每天早上都一起去上課。", null, "Sáng nào tôi và em gái cũng cùng nhau đi học.", "My younger sister and I go to class together every morning.", "Hãy nói bạn và một người thân làm gì cùng nhau mỗi ngày.", "S + 和 + N + 每天 + 都 + 一起 + V。", "S + and + N + V + together + every + morning."],
      ["林先生很忙，昨天去上海，今天去北京。", null, "Ông Lâm rất bận, hôm qua đi Thượng Hải, hôm nay đi Bắc Kinh.", "Mr. Lin is busy: he went to Shanghai yesterday and goes to Beijing today.", "Hãy kể một người hôm qua và hôm nay đi đâu.", "S + 很忙， + 昨天 + 去 + Place， + 今天 + 去 + Place。", "S + be + busy, + went + Place + yesterday, + goes + Place + today."],
      ["媽媽早上在醫院上班，晚上教中文。", null, "Buổi sáng mẹ làm ở bệnh viện, buổi tối dạy tiếng Trung.", "Mom works at the hospital in the morning and teaches Chinese in the evening.", "Hãy kể hai hoạt động của một người vào hai buổi khác nhau.", "S + Time + 在 + Place + 上班， + Time + 教 + O。", "S + works + at + the + Place + in + Time + and + teaches + O + in + Time."],
      ["小花早上學習，下午工作。", null, "Tiểu Hoa buổi sáng học, buổi chiều làm việc.", "Xiaohua studies in the morning and works in the afternoon.", "Hãy kể một ngày của bạn theo từng buổi.", "S + 早上 + V， + 下午 + V。", "S + V + in + the + morning + and + V + in + the + afternoon."],
      ["明天晚上八點見！", null, "Hẹn tám giờ tối mai gặp!", "See you at eight tomorrow night!", "Hãy hẹn gặp một người vào một giờ cụ thể.", "Time + Num + 點見！", "See + you + at + Num + Time!"],
      ["我十月二十一號生日。", null, "Sinh nhật tôi là ngày hai mươi mốt tháng mười.", "My birthday is on October 21st.", "Hãy nói sinh nhật của bạn bằng tháng và số.", "S + N + Num + 號 + 生日。", "My + birthday + be + on + N + Num."],
      ["和你在一起，每分每秒都很開心。", null, "Ở bên bạn, từng phút từng giây tôi đều thấy vui.", "I'm happy every minute I'm with you.", "Hãy nói bạn thấy thế nào khi ở bên một người bằng 每分每秒.", "和 + 你 + 在一起， + 每分每秒 + 都 + 很 + Adj。", "S + be + Adj + every + minute + S + be + with + O."],
    ],
  },
  {
    id: "clothes_and_preferences",
    prefix: "b03e",
    pool: "application",
    title: { en: "Clothes and preferences", vi: "Thử đồ và nhận xét" },
    items: [
      ["這件衣服有點小。", null, "Chiếc áo này hơi nhỏ.", "This shirt is a little small.", "Hãy nêu một điểm chưa vừa ý khi thử đồ bằng 有點.", "這 + M + N + 有點 + Adj。", "This + N + be + a + little + Adj."],
      ["那件太長了。", null, "Chiếc kia dài quá.", "That one is too long.", "Hãy đổi 長 thành một tính từ khác.", "那 + M + 太 + Adj + 了。", "That + one + be + too + Adj."],
      ["我喜歡紅色的衣服。", null, "Tôi thích quần áo màu đỏ.", "I like red clothes.", "Hãy nói bạn thích quần áo màu gì.", "S + 喜歡 + Adj + 的 + N。", "S + like + Adj + N."],
      ["這件衣服真的很漂亮。", null, "Chiếc áo này đẹp thật.", "This shirt is really pretty.", "Hãy dùng 真的 rất tự nhiên để khen một món đồ.", "這 + M + N + 真的 + 很 + Adj。", "This + N + be + really + Adj."],
      ["我覺得這兩件都很好看。", null, "Tôi thấy cả hai chiếc đều đẹp.", "I think both of these look nice.", "Hãy dùng 都 để nhận xét cả hai món.", "S + 覺得 + 這 + Num+M + 都 + 很 + Adj。", "S + think + both + N + look + Adj."],
      ["這件不太好看。", null, "Chiếc này trông không đẹp lắm.", "This one does not look very nice.", "Hãy nêu một nhận xét nhẹ nhàng với 不太.", "這 + M + 不太 + Adj。", "This + one + does + not + look + very + Adj."],
      ["那件衣服新不新？", null, "Chiếc áo kia có mới không?", "Is that shirt new?", "Hãy hỏi một đồ vật có mới không theo mẫu 新不新.", "那 + M + N + Adj + 不 + Adj？", "Be + that + N + Adj?"],
      ["這雙鞋有點舊。", null, "Đôi giày này hơi cũ.", "These shoes are a little worn.", "Hãy dùng 雙 và 有點 để tả một đôi giày.", "這 + M + N + 有點 + Adj。", "These + N + be + a + little + Adj."],
      ["這雙鞋非常好看。", null, "Đôi giày này rất đẹp.", "These shoes look great.", "Hãy dùng 非常 để khen mạnh hơn 很.", "這 + M + N + 非常 + Adj。", "These + N + look + Adj."],
    ],
  },
  {
    id: "gifts_and_calls",
    prefix: "b04e",
    pool: "application",
    title: { en: "Gifts, calls and daily actions", vi: "Quà tặng, gọi điện và sinh hoạt" },
    items: [
      ["我想送她一件禮物。", null, "Tôi muốn tặng cô ấy một món quà.", "I want to give her a gift.", "Hãy nói bạn muốn tặng quà cho ai, dùng 送.", "S + 想 + 送 + O + Num+M + N。", "S + want + to + give + O + N."],
      ["我送她一件新衣服。", null, "Tôi tặng cô ấy một chiếc áo mới.", "I am giving her a new shirt.", "Hãy đổi món quà trong câu có hai tân ngữ.", "S + 送 + O + Num+M + Adj + N。", "S + be + V-ing + O + Adj + N."],
      ["我給她買一杯奶茶。", null, "Tôi mua cho cô ấy một ly trà sữa.", "I am buying her a cup of milk tea.", "Hãy nói bạn mua gì cho một người khác.", "S + 給 + O + 買 + Num+M + N。", "S + be + V-ing + O + a + cup + of + N."],
      ["她不喝奶茶。", null, "Cô ấy không uống trà sữa.", "She does not drink milk tea.", "Hãy dùng 不 để nói về một thói quen.", "S + 不 + 喝 + O。", "S + do + not + drink + O."],
      ["我在家做飯。", null, "Tôi nấu ăn ở nhà.", "I cook at home.", "Hãy nói bạn làm một việc ở đâu bằng 在.", "S + 在 + Place + 做飯。", "S + cook + at + Place."],
      ["他每天很晚回家。", null, "Ngày nào anh ấy cũng về nhà rất muộn.", "He gets home very late every day.", "Hãy nói giờ về nhà thường ngày của bạn.", "S + 每天 + 很 + 晚 + 回家。", "S + V + very + late + every + day."],
      ["我明天去書店買書。", null, "Ngày mai tôi đi nhà sách mua sách.", "Tomorrow I am going to the bookstore to buy books.", "Hãy dùng 去 và 買 để nói bạn đi đâu mua đồ.", "S + Time + 去 + Place + 買 + O。", "Time + S + be + going + to + Place + to + buy + O."],
      ["我想打電話給老師。", null, "Tôi muốn gọi điện cho thầy cô.", "I want to call my teacher.", "Hãy đổi người bạn muốn gọi.", "S + 想 + 打電話 + 給 + O。", "S + want + to + call + O."],
      ["她現在在學校上課。", null, "Bây giờ cô ấy đang học ở trường.", "She is in class at school right now.", "Hãy dùng 在 để nói người đó đang ở đâu và làm gì.", "S + 現在 + 在 + Place + 上課。", "S + be + in + class + at + Place + right + now."],
      ["你想喝咖啡還是奶茶？", null, "Bạn muốn uống cà phê hay trà sữa?", "Would you like coffee or milk tea?", "Hãy đổi hai lựa chọn và đặt câu hỏi bằng 還是.", "S + 想 + 喝 + N + 還是 + N？", "Would + S + like + N + or + N?"],
    ],
  },
  {
    id: "appointments_and_market",
    prefix: "b05e",
    pool: "application",
    title: { en: "Making plans and shopping", vi: "Hẹn gặp và đi chợ" },
    items: [
      ["我來北京三年了。", null, "Tôi đến Bắc Kinh được ba năm rồi.", "I have been in Beijing for three years.", "Hãy nói bạn đã ở một nơi bao nhiêu năm.", "S + 來 + Place + Num + 年 + 了。", "S + have + been + in + Place + for + Num + years."],
      ["我在這裡工作十三年了。", null, "Tôi làm việc ở đây được mười ba năm rồi.", "I have worked here for thirteen years.", "Hãy hỏi rồi nói bạn đã làm việc ở một nơi bao lâu.", "S + 在 + Place + 工作 + Num + 年 + 了。", "S + have + V-ed + here + for + Num + years."],
      ["我們下午五點半見。", null, "Chúng ta gặp nhau lúc năm giờ rưỡi chiều.", "Let's meet at half past five in the afternoon.", "Hãy hẹn gặp vào một giờ rưỡi bất kỳ.", "S + 下午 + Num + 點半 + 見。", "Let's + meet + at + Time."],
      ["我這個星期日回越南。", null, "Chủ nhật này tôi về Việt Nam.", "I am going back to Vietnam this Sunday.", "Hãy nói khi nào bạn về quê vào tuần này.", "S + 這個 + 星期日 + 回 + Place。", "S + be + going + back + to + Place + this + Time."],
      ["今天只有十幾個人來。", null, "Hôm nay chỉ có mười mấy người đến.", "Only a dozen or so people came today.", "Hãy đổi 十幾 thành một số lượng ước chừng khác.", "Time + 只有 + 十幾 + M + 人 + 來。", "Only + Num + N + came + Time."],
      ["上禮拜每天都有幾十個人。", null, "Tuần trước ngày nào cũng có mấy chục người.", "There were dozens of people every day last week.", "Hãy phân biệt 十幾 và 幾十 khi nói số người.", "上 + 禮拜 + 每天 + 都有 + 幾十 + M + 人。", "There + be + Num + N + every + day + Time."],
      ["蘋果一斤八十塊。", null, "Táo giá tám mươi đô la Đài Loan một cân Đài.", "The apples cost eighty Taiwan dollars per Taiwanese catty.", "Hãy đổi giá một cân táo rồi đọc lại.", "N + 一斤 + Num + 塊。", "N + cost + Num + Taiwan + dollars + per + M."],
      ["那我要買三斤蘋果。", null, "Vậy tôi muốn mua ba cân Đài táo.", "Then I would like to buy three Taiwanese catties of apples.", "Hãy nói bạn muốn mua bao nhiêu cân trái cây.", "那 + S + 要 + 買 + Num+M + N。", "Then + S + would + like + to + buy + Num + M + of + N."],
      ["今天我沒時間去看老師。", null, "Hôm nay tôi không có thời gian đi thăm thầy cô.", "I don't have time to visit my teacher today.", "Hãy nói hôm nay bạn không có thời gian làm việc gì.", "Time + S + 沒時間 + 去 + 看 + O。", "S + don't + have + time + to + visit + O + Time."],
      ["下禮拜一是幾月幾號？", null, "Thứ Hai tuần sau là ngày mấy tháng mấy?", "What is the date next Monday?", "Hãy hỏi ngày tháng của một ngày trong tuần.", "下 + 禮拜一 + 是 + 幾月幾號？", "What + be + the + date + Time?"],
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


// Traditional Chinese has paired word cards alongside sentence practice.

const MEANING = {
  零: "số 0", 一: "số 1", 二: "số 2 (đọc số, thứ tự)", 三: "số 3", 四: "số 4", 五: "số 5", 六: "số 6", 七: "số 7", 八: "số 8", 九: "số 9", 十: "số 10",
  兩: "hai (đứng trước lượng từ)", 嗎: "…à? (trợ từ hỏi)", 阿: "A… (tiền tố thân mật)", 的: "của (trợ từ)", 和: "và (liên từ)",
  日: "ngày (trong tháng, văn viết)", 天: "ngày (đơn vị thời gian)", 國: "nước, quốc gia", 個: "cái, người (lượng từ chung)", 位: "vị (lượng từ lịch sự chỉ người)",
  隻: "con (lượng từ cho chó, mèo, chim…)", 本: "quyển (lượng từ sách)", 張: "tờ, cái (lượng từ vật phẳng)", 把: "cái (lượng từ vật có cán)",
  條: "con, cái (lượng từ vật dài)", 件: "chiếc, việc (lượng từ cho áo và sự việc)", 頭: "con (lượng từ cho gia súc như bò, lợn)",
};
const CLASSES = [
  "零一二三四五六七八九十兩".split(""),
  ["百", "千", "萬", "十萬", "百萬", "千萬", "億"],
  "個位隻本張把條件頭".split(""),
  ["阮文日", "王小明", "大衛", "瑪麗", "小安", "小麗", "河內", "越南", "中國", "臺灣", "美國", "英國"],
  ["哥哥", "弟弟", "妹妹", "媽媽", "先生", "太太", "小姐", "同學", "老師", "學生", "醫生", "工程師", "護士", "人"],
  ["我", "你", "他", "她"],
  ["狗", "貓", "雞", "豬", "羊", "鴨", "牛", "魚", "蛇"],
  ["書", "筆", "報紙", "紙", "桌子", "椅子", "刀", "路", "衣服", "事情", "床", "河", "電話", "號碼", "辭典"],
  ["是", "不", "不是", "嗎", "誰", "哪", "什麼", "也", "都", "和", "而", "的", "幾", "多少", "有", "沒有", "這", "那", "阿", "好"],
  ["謝謝", "不客氣", "對不起", "沒關係", "再見", "大家", "知道", "中文", "生日", "年", "月", "日", "天", "今天", "國"],
];
// Words whose meanings could both fit the same cue: never offered together.
const TWINS = [["日", "天", "號"], ["二", "兩"], ["幾", "多少"], ["年", "月"], ["星期", "禮拜", "周"], ["一共", "總共"],
  ["上午", "早上"], ["昨天", "前天", "後天"], ["醫生", "醫院"], ["來", "到"], ["沒關係", "沒事"], ["隻", "頭"],
  ["多大", "多大年紀"]];
const lessonWords = [];
const seenWords = new Set();
// The dictionary uses a full tone in 哎呀. The neutral-tone variant remains valid in speech.
const readingOf = (word) => word === "哎呀" ? "āi yā" : pinyin(word, { sentenceCase: false, toneSandhi: false });
const readingKey = (reading) => reading.toLowerCase().normalize("NFD").replace(/[^\p{L}\p{M}]/gu, "");
const lessonFiles = readdirSync(join(root, "tools", "lessons")).filter((name) => /^bai_\d+\.json$/.test(name)).sort();
const lessons = lessonFiles.map((file) => {
  const lesson = JSON.parse(readFileSync(join(root, "tools", "lessons", file), "utf8"));
  return { ...lesson, vocabulary: [...lesson.vocabulary, ...(lesson.supplementalVocabulary ?? [])] };
});
for (const lesson of lessons) {
  const words = [];
  const supplements = new Set(lesson.supplementalVocabulary?.map(([word]) => word));
  for (const [word, reading, meaning] of lesson.vocabulary) {
    const expected = readingOf(word);
    if (readingKey(reading) !== readingKey(expected)) {
      throw new Error(`${lesson.title}: ${word} has '${reading}', generated '${expected}'`);
    }
    if (seenWords.has(word)) continue;
    seenWords.add(word);
    words.push({ word, meaning: MEANING[word] ?? meaning, supplemental: supplements.has(word) });
  }
  const { core, secondary } = lesson.wordPriority ?? {};
  if (!Array.isArray(core) || !core.length || !Array.isArray(secondary) || !secondary.length) {
    throw new Error(`${lesson.title}: wordPriority needs nonempty core and secondary lists`);
  }
  const orderedWords = [...core, ...secondary];
  const priority = new Map(orderedWords.map((word, index) => [word, index]));
  if (priority.size !== orderedWords.length) throw new Error(`${lesson.title}: repeated word in wordPriority`);
  const newWords = new Set(words.map(({ word }) => word));
  const missing = orderedWords.filter((word) => !newWords.has(word));
  if (missing.length) throw new Error(`${lesson.title}: prioritized words not introduced by this lesson: ${missing.join(", ")}`);
  lessonWords.push({ words, priority });
}
const twinOf = (a, b) => TWINS.some((pair) => pair.includes(a) && pair.includes(b));

/** Three other words of the same kind, the nearest ones in the list first; never a twin of the word. */
function wrongWords(word, lesson) {
  const group = CLASSES.find((c) => c.includes(word)) ?? [];
  const index = lesson.findIndex((w) => w.word === word);
  const near = (list) => list
    .filter((w) => w.word !== word && !twinOf(w.word, word))
    .sort((a, b) => Math.abs(lesson.indexOf(a) - index) - Math.abs(lesson.indexOf(b) - index));
  const same = near(lesson.filter((w) => group.includes(w.word)));
  const others = near(lesson.filter((w) => !group.includes(w.word) && [...w.word].length === [...word].length));
  return [...same, ...others, ...near(lesson)].map((w) => w.word).filter((w, i, all) => all.indexOf(w) === i).slice(0, 3);
}

const hanCharacters = JSON.parse(readFileSync(join(root, "tools", "lessons", "han_characters.json"), "utf8"));
const reference = vocabularyReference(lessons, hanCharacters, readingOf, (word, meaning) => MEANING[word] ?? meaning);

function readingAlternatives(text, reading, spokenReading = reading) {
  const chars = [...text.replaceAll("這兒", "這")].filter((ch) => /\p{Script=Han}/u.test(ch));
  const alternates = { 和: ["hàn", "hé"], 個: ["gè", "ge"] };
  const variants = reading.split(" ").reduce((prefixes, syllable, index) => {
    const pair = alternates[chars[index]];
    const alternate = pair ? syllable.replace(new RegExp(`^${pair[0]}`, "iu"), (match) =>
      match === pair[0] ? pair[1] : pair[1][0].toUpperCase() + pair[1].slice(1)) : syllable;
    return prefixes.flatMap((prefix) => [...new Set([syllable, alternate])].map((variant) => [...prefix, variant]));
  }, [[]]).map((syllables) => syllables.join(" "));
  const accepted = new Set([...variants, spokenReading]);
  accepted.delete(reading);
  return accepted.size ? { readingAlternatives: { "zh-Hant-TW": [...accepted] } } : {};
}

const wordCategories = [];
lessonWords.forEach(({ words, priority }, lessonIndex) => {
  const number = lessonIndex + 1;
  wordCategories.push(
    { id: `words_lesson${number}`, prefix: `vocab${String.fromCharCode(97 + lessonIndex)}`, kind: "word", title: { en: `Lesson ${number} words`, vi: `Từ vựng bài ${number}` }, words, priority,
      note: "Hãy nhìn mặt chữ, đọc to rồi nhớ nghĩa của từ." },
    { id: `typing_lesson${number}`, prefix: `spell${String.fromCharCode(97 + lessonIndex)}`, kind: "typing", title: { en: `Lesson ${number} readings`, vi: `Gõ pinyin bài ${number}` }, words, priority,
      note: "Hãy gõ pinyin có dấu hoặc số thanh (1–4, thanh nhẹ dùng 5 hoặc 0)." },
  );
});

function writeWordCards() {
  const dir = join(phraseRoot, "zh-Hant-TW");
  for (const category of wordCategories) {
    // Assign IDs and distractors in source order so changing study priority preserves existing progress.
    const originalWords = category.words.filter(({ supplemental }) => !supplemental);
    const meanings = new Map(category.words.map(({ word, meaning }) => [word, meaning]));
    const phrases = category.words.map(({ word, meaning, supplemental }, index) => {
      const wrong = wrongWords(word, supplemental ? category.words : originalWords);
      const reading = readingOf(word);
      return {
        id: idOf(category, index),
        level: "A1",
        frequency: 4,
        text: { "zh-Hant-TW": word, vi: meaning },
        reading: { "zh-Hant-TW": reading },
        ...readingAlternatives(word, reading, pinyin(word, { sentenceCase: false })),
        note: { vi: category.note },
        grammar: { "zh-Hant-TW": category.kind === "word" ? "Từ vựng" : "Gõ pinyin" },
        distractors: { "zh-Hant-TW": wrong },
        distractorReadings: { "zh-Hant-TW": wrong.map(readingOf) },
        ...(category.kind === "word" ? { meaningDistractors: wrong.map(text => meanings.get(text)) } : {}),
      };
    });
    const rank = ({ text }) => category.priority.get(text["zh-Hant-TW"]) ?? category.priority.size;
    phrases.sort((a, b) => rank(a) - rank(b));
    writeFileSync(join(dir, `${category.id}.json`), `${JSON.stringify(phrases, null, 2)}
`, "utf8");
  }
}

function writeLanguage(tag, makePhrase) {
  const dir = join(phraseRoot, tag);
  mkdirSync(dir, { recursive: true });
  const currentIds = new Set([...categories, ...(tag === "zh-Hant-TW" ? wordCategories : [])].map(({ id }) => id));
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

const equivalentCues = [
  ["adjq_001", "adjq_003"],
  ["qty_007", "cost_004"],
];
const dialogueChoices = JSON.parse(readFileSync(join(root, "tools", "dialogue_choices.json"), "utf8"));
const byCategory = new Map(categories.map((category) => [category.id, category]));
const choicesByLesson = new Map(lessons.flatMap(({ categories: groupIds }) => {
  const replies = groupIds.flatMap((group) => {
    const category = byCategory.get(group);
    return category.items.flatMap((row, index) => {
      if (!row) return [];
      const id = idOf(category, index);
      const [text, meaning] = questionOf(id).lead;
      return [
        [id, { text: row[0], meaning: row[2] }],
        [`${id}:lead`, { text, meaning }],
      ];
    });
  });
  const byId = new Map(replies);
  return groupIds.map((group) => [group, byId]);
}));
const answerIds = new Set(categories.flatMap(category => category.items.flatMap((row, index) => row ? [idOf(category, index)] : [])));
for (const id of Object.keys(dialogueChoices)) {
  if (!answerIds.has(id)) throw new Error(`${id}: choice set has no corresponding question`);
}
const meaningKey = (text) => text.toLowerCase().replace(/[^\p{L}\p{M}\p{N}]+/gu, "");

function chineseChoices(categoryId, id) {
  const replies = choicesByLesson.get(categoryId);
  const answer = replies.get(id);
  const equivalents = equivalentCues.find((ids) => ids.includes(id)) ?? [];
  const lead = replies.get(`${id}:lead`);
  const usedTexts = new Set([meaningKey(answer.text), meaningKey(lead.text)]);
  const usedMeanings = new Set([meaningKey(answer.meaning)]);
  const selected = dialogueChoices[id];
  if (!Array.isArray(selected) || selected.length !== 3) {
    throw new Error(`${id}: needs three reviewed dialogue choices`);
  }
  return selected.map(otherId => {
    const reply = replies.get(otherId);
    if (!reply || equivalents.includes(otherId)) {
      throw new Error(`${id}: invalid dialogue choice ${otherId}`);
    }
    if (reply.text.endsWith("？") !== answer.text.endsWith("？")) {
      throw new Error(`${id}: dialogue choice ${otherId} has a different question form`);
    }
    const text = meaningKey(reply.text);
    const meaning = meaningKey(reply.meaning);
    if (usedTexts.has(text) || usedMeanings.has(meaning)) {
      throw new Error(`${id}: dialogue choice ${otherId} repeats the answer, the lead-in or another choice`);
    }
    usedTexts.add(text);
    usedMeanings.add(meaning);
    return reply;
  });
}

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
  "不好意思", "什麼樣", "今年", "厲害", "叔叔", "可愛", "名字", "喜歡", "多大", "女兒", "客氣", "容易", "怎麼樣", "房間", "所以", "早安", "有點", "朋友", "樣子", "每天", "漂亮", "漢語", "牛奶", "眼睛", "冷氣", "窗戶", "紅色", "聰明", "衣櫃", "覺得", "認真", "認識", "請問", "警察", "開心", "阿姨", "電腦", "電視", "非常", "頭髮", "高興", "鼻子",
  "一起", "上班", "上課", "今天", "公車", "北京", "週末", "咖啡", "喜歡", "學習", "旅行", "日本", "明天", "昨天", "時候", "晚上", "朋友", "東西", "每天", "睡覺", "聊天", "自行車", "認識", "請問", "貴姓", "走路", "還是", "醫院", "電影", "電視",
  "一共", "一起", "上海", "上班", "上課", "下午", "中午", "什麼時候", "今天", "便宜", "北京", "咖啡", "多大年紀", "多少錢", "已經", "早上", "明天", "星期", "昨天", "晚上", "朋友", "每分每秒", "每天", "睡覺", "總共", "蘋果", "西瓜", "認識", "請問", "電視",
  "小姐", "知道", "事情", "星期", "阿南", "而是", "是不是", "十萬", "百萬", "千萬",
];

// Every bad blank is reported together at the end, not one run at a time.
const chunkErrors = [];
const count = (text, part) => text.split(part).length - 1;

function checkChunk(id, sentence, chunk, chinese) {
  const fail = (why) => {
    chunkErrors.push(`${id}: blank '${chunk}' ${why} in '${sentence}'`);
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
  const { lead, c } = questionOf(id);
  const d = chineseChoices(category.id, id);
  checkChunk(id, zh, c[0], true);
  // The hand-written readings of the sentences double as a check of the pinyin table.
  const derived = pinyin(zh);
  if (reading && derived.toLowerCase() !== reading.toLowerCase()) console.warn(`${id}: written '${reading}', derived '${derived}'`);
  return {
    id,
    level: "A1",
    frequency: index < 4 ? 5 : 4,
    text: { "zh-Hant-TW": zh, vi },
    reading: { "zh-Hant-TW": derived },
    ...readingAlternatives(zh, derived),
    note: { vi: note },
    grammar: { "zh-Hant-TW": formula ?? chineseGrammar(zh) },
    leadIn: { "zh-Hant-TW": lead[0], vi: lead[1] },
    leadInReading: { "zh-Hant-TW": pinyin(lead[0]) },
    distractors: { "zh-Hant-TW": d.map(({ text }) => text) },
    distractorReadings: { "zh-Hant-TW": d.map(({ text }) => pinyin(text)) },
    meaningDistractors: d.map(({ meaning }) => meaning),
    cloze: { "zh-Hant-TW": [c[0]] },
  };
});

writeLanguage("en-US", (category, [, , vi, en, note, , formula], index) => {
  const id = idOf(category, index);
  const { lead, e, ec } = questionOf(id);
  if (ec) checkChunk(id, en, ec[0], false);
  return {
    id,
    level: "A1",
    frequency: index < 4 ? 5 : 4,
    text: { "en-US": en, vi },
    note: { vi: note },
    grammar: { "en-US": formula ?? englishGrammar(category.id) },
    leadIn: { "en-US": lead[2], vi: lead[1] },
    ...(e ? { distractors: { "en-US": e } } : {}),
    ...(ec ? { cloze: { "en-US": ec } } : {}),
  };
});

writeWordCards();
writeFileSync(join(phraseRoot, "..", "vocabulary.json"), `${JSON.stringify(reference, null, 2)}\n`, "utf8");

// The sentences are studied lesson by lesson: every category names the lesson (course file) it belongs to.
const lessonOf = (categoryId) => {
  const index = lessons.findIndex((lesson) => lesson.categories.includes(categoryId));
  if (index < 0) throw new Error(`category ${categoryId} belongs to no lesson in tools/lessons`);
  return index + 1;
};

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
  categories: [
    ...categories.map(({ id, prefix, pool, title, shortTitle }) => ({
      id, idPrefix: prefix, pool, title: { en: title.en }, shortTitle, lesson: lessonOf(id),
    })),
    ...wordCategories.map(({ id, prefix, kind, title }, index) => ({ id, idPrefix: prefix, pool: "reflex", title: { en: title.en }, kind, languages: ["zh-Hant-TW"], lesson: Math.floor(index / 2) + 1 })),
  ],
};

writeFileSync(
  join(root, "app", "src", "main", "assets", "learning", "manifest.json"),
  `${JSON.stringify(manifest, null, 2)}\n`,
  "utf8",
);

console.log(`Generated ${categories.reduce((sum, category) => sum + category.items.filter(Boolean).length, 0)} beginner items in ${categories.length} categories, and ${wordCategories.reduce((sum, c) => sum + c.words.length, 0)} word cards in ${wordCategories.length}.`);

if (chunkErrors.length) {
  console.error(chunkErrors.join(String.fromCharCode(10)));
  process.exitCode = 1;
}

// The rules of docs/CHINESE_CONTENT_RULES.md: a new lesson that breaks one fails the generation.
if (!checkLessons()) process.exitCode = 1;
