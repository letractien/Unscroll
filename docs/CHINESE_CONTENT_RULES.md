# Bộ rule nội dung tiếng Trung phồn thể

Dùng mỗi khi thêm một bài từ file PDF. **Mỗi file PDF là một bài**, đủ cho **1–2 tuần học**.

Thứ tự ưu tiên khi các yêu cầu đá nhau: **1. ngữ pháp → 2. từ mới → 3. tình huống**. Chỗ nào phải nhường thì ghi rõ trong hồ sơ bài.

## 1. Hồ sơ của mỗi bài

| File | Nội dung |
|---|---|
| `tools/lessons/bai_NN.json` | PDF nguồn, các nhóm câu thuộc bài, từ vựng, điểm ngữ pháp, tình huống |
| `tools/lessons/shared.json` | Rule chung: cỡ bài, từ chức năng được dùng tự do, lượng từ của từng danh từ, cấu trúc chưa học |

Trong `bai_NN.json`:

* `categories`: mỗi nhóm câu thuộc đúng một bài.
* `advancedCategory`: nhóm hội thoại nâng cao của bài. App giới thiệu các câu trong nhóm này sau phần câu nền tảng.
* `vocabulary`: mọi từ trong bảng 生詞, viết theo Đài Loan, kèm pinyin và nghĩa.
* `excludedVocabulary` (`word`, `reason`) và `excludedGrammar` (`id`, `reason`): phần cố ý không luyện.
* `grammar`: mỗi điểm ngữ pháp của PDF, kèm `pattern` (biểu thức nhận ra câu dùng điểm đó).
* `situations`: mỗi hội thoại hoặc hoạt động của PDF, kèm id các câu luyện nó.
* `pdfExamples`: id của các câu được bổ sung hoặc điều chỉnh trong lượt đối chiếu, kèm số trang của ví dụ, hình minh họa hoặc bài tập nguồn. Câu dẫn có thể được biên soạn để ví dụ dùng được dưới dạng hỏi đáp.
* `teaches`: id trong `laterStructures` mà từ bài này được phép dùng.
* `supportVocabulary`: cụm bổ trợ ngoài bảng 生詞, dùng trong câu và câu dẫn.
* `cardOnlyVocabulary` và `cardOnlyReason`: từ chỉ học bằng thẻ từ (xem mục 3b), không đòi câu.

## 2. Rule

### Cỡ bài
* 35–70 câu mỗi bài: mặc định 5 câu mới mỗi ngày, học trong 7–14 ngày.
* Chia thành 4–7 nhóm, mỗi nhóm 8–10 câu. Mỗi nhóm bám một tình huống hoặc một điểm ngữ pháp.
* Tính riêng nhóm hội thoại nâng cao có 6–7 câu mỗi bài. Tổng số câu nâng cao bằng 10% số câu nền tảng của cả khóa, làm tròn đến câu gần nhất.

### 1. Ngữ pháp
* Mỗi điểm ngữ pháp của PDF có ít nhất **3 câu để học**: nên có khẳng định, phủ định và câu hỏi khi cấu trúc cho phép.
* Không dùng cấu trúc của bài sau (`了`, `把` xử trí, `被`, `過`, `著`, `比`, `因為/所以`, `如果`).
* Lượng từ đúng theo bảng `measureWords`. Danh từ mới thì thêm vào bảng, tra từ điển Bộ Giáo dục Đài Loan.
* Khi các phương án chỉ khác lượng từ, loại phương án có lượng từ cũng đúng cho cùng danh từ.

### 2. Từ mới
* Mỗi từ trong bảng 生詞 xuất hiện trong ít nhất **1 câu để học** và **2 câu** của bài (tính cả câu dẫn).
* Câu, câu dẫn và lựa chọn dùng chữ thuộc bài này hoặc bài trước, cộng từ chức năng trong `shared.json`. Ghi cụm bổ trợ ngoài bảng từ vào `supportVocabulary` của bài.

### 3. Tình huống
* Mỗi hội thoại, bài khóa, hoạt động của PDF là một tình huống với ít nhất **3 câu**.
* Mỗi câu thuộc ít nhất một tình huống.
* Câu phải là câu người Đài Loan nói được trong tình huống đó.
* **Không dùng câu tính toán** (cộng, trừ, nhân, chia) và **không dùng dãy số điện thoại dài**: người học thấy không hữu ích. Số lớn chỉ luyện bằng câu đọc số trong ngữ cảnh (dân số, số học sinh, giá tiền, số ngày).

### Ngôn ngữ Đài Loan
* Phồn thể theo cách dùng Đài Loan, kể cả khi PDF viết khác: `辭典` (không `詞典`), `沒關係`, `號`, `豬`, `河內`.
* Ưu tiên nghĩa và cách đọc của từ hiện đại theo [國語辭典簡編本](https://dict.concised.moe.edu.tw/). Dùng [重編國語辭典修訂本](https://dict.revised.moe.edu.tw/) để kiểm tra nghĩa hoặc âm đọc bổ sung. Với tên riêng và cụm không có mục tra riêng, đối chiếu từng thành phần và nghĩa của cả cụm. Bản dữ liệu đối chiếu của cả hai từ điển là 2026-09-29.
* Pinyin có dấu thanh và tách âm tiết để dễ luyện thanh. Hậu tố 兒 trong 這兒 nhập vào âm trước thành `zhèr`. Viết hoa đầu câu, tên riêng và phần tên đứng sau họ. Thẻ từ và phần tra cứu hiện thanh gốc của 一 và 不. Câu luyện hiện biến điệu theo ngữ cảnh. Dữ liệu âm thanh đi theo pinyin của mục tương ứng. Khi gõ pinyin, cả thẻ từ lẫn câu chấp nhận thanh gốc ghi trong từ điển và biến điệu đúng của 一 và 不. Liên từ 和 hiển thị `hàn` và chấp nhận cả `hé`. Lượng từ 個 hiển thị `gè` và chấp nhận cả `ge`. [Quy ước biến điệu của Bộ Giáo dục Đài Loan](https://dict.concised.moe.edu.tw/page.jsp?ID=55&la=1&powerMode=0)
* Tra bộ thủ theo [CNS11643](https://data.gov.tw/dataset/5961). Tra âm Hán Việt theo [Hán Việt tự điển của Thiều Chửu](https://github.com/catusf/tudien) và [Từ điển Hán Nôm](https://hvdic.thivien.net/), chọn âm phù hợp với nghĩa đang dạy. Ví dụ, 好 trong 好喝 đọc Hán Việt là *hảo* và trong 愛好 là *hiếu*.
* Khóa giữ `姐姐` và `護士` theo PDF. Thẻ `護士` ghi rõ đây là cách gọi cũ tại Đài Loan. Chức danh hiện dùng là `護理師`. [Mục 護士 trong bản giản biên](https://dict.concised.moe.edu.tw/dictView.jsp?ID=20023&la=0&powerMode=0).

### Đối chiếu từ vựng 5 bài

Rà soát ngày 05/12/2026 bao gồm 465 lượt từ, tương ứng 405 từ và cụm khác nhau. Cách đọc của 366 mục khớp bản giản biên và 16 mục khớp bản tu đính. 23 mục còn lại được đối chiếu theo thành phần và cách dùng dưới đây. Nghĩa tiếng Việt diễn đạt nghĩa được dạy trong bài. [Bản giản biên 2026-09-29](https://language.moe.gov.tw/001/Upload/Files/site_content/M0001/respub/dict_concised_download.html), [bản tu đính 2026-09-29](https://language.moe.gov.tw/001/Upload/Files/site_content/M0001/respub/dict_reviseddict_download.html).

Với 23 mục ngoài danh sách mục từ chính, cách đọc được đối chiếu theo các thành phần và nghĩa theo ngữ cảnh:

* Tên riêng 阮文日、王小明、大衛、瑪麗、小安、小麗、小蘭、北京、上海 ghép từ âm đọc của từng chữ. [Cách viết địa danh của Hội đồng Sự vụ Đại lục Đài Loan](https://www.mac.gov.tw/cp.aspx?n=DB65945783B1F7D3&s=121C309B120E6BEF).
* 越文 là dạng rút gọn của 越南文. 超市 là dạng rút gọn của 超級市場. [Cách dùng 越文 trong biểu mẫu Đài Loan](https://www.eso.taichung.gov.tw/media/1066019/%E6%89%BF%E8%A1%A807-af-t24%E5%A4%96%E5%9C%8B%E4%BA%BA%E9%A0%90%E5%AE%9A%E5%B7%A5%E4%BD%9C%E5%85%A7%E5%AE%B9%E8%AA%AA%E6%98%8E%E6%9B%B8-%E8%B6%8A%E5%8D%97%E6%96%87-9808%E7%89%88.pdf), [phụ lục từ viết tắt của Bộ Giáo dục](https://dict.revised.moe.edu.tw/appendix.jsp?ID=45&la=1&page=4&powerMode=0).
* 十萬、什麼樣、午安、好久不見、打遊戲、小聲、好喝、洗漱、沒問題、多少錢、什麼時候、多大年紀 dùng nghĩa ghép hoặc nghĩa của cả lời chào, câu hỏi. [Cách dùng 午安, 好久不見 và 沒問題](https://sparc.nfu.edu.tw/~pljuan/life/jp2.htm), [cách dùng 打遊戲](https://enews.ccu.edu.tw/p/406-1089-58919%2Cr586.php?Lang=zh-tw), [cách dùng 洗漱](https://www.rocma.edu.tw/life-educate/rocmalife-f), [câu hỏi 多大年紀 của NAER](https://coct.naer.edu.tw/corevoc.jsp?page=56).

不客氣 trên thẻ là lời đáp cảm ơn theo kho ngữ liệu của Viện Nghiên cứu Giáo dục Quốc gia Đài Loan (NAER). Thẻ hiện thanh gốc `bù kè qì` và chấp nhận cách nói `bú kè qì`. Nghĩa hỏi tuổi của 多大 được đối chiếu với mẫu hỏi tuổi hiện đại. [Không có gì trong kho ngữ liệu NAER](https://coct.naer.edu.tw/corevoc.jsp?page=39), [cách dùng 多大 của NAER](https://coct.naer.edu.tw/corevoc.jsp?page=2).

Phần câu gồm 376 câu và 376 lượt câu dẫn. Pinyin được đối chiếu với mục từ hoặc âm của các thành phần trong hai bản từ điển. Nghĩa tiếng Việt được đọc lại cùng câu nguồn và ngữ cảnh. Bài 4 dùng mẫu `去不去` trước địa điểm trong câu `那你明天去不去中國？`. [Bảng ngữ pháp TBCL](https://coct.naer.edu.tw/MTSS/grammar.jsp).

Đợt rà soát này sửa nghĩa `老闆` thành “chủ cửa hàng, chủ doanh nghiệp” vì từ này dùng cho cả nam và nữ. `菜` bao gồm rau và món ăn. Trong đoạn giới thiệu ở bài 4, `我給你介紹我的老師` nói người được giới thiệu là giáo viên của người nói. [老闆](https://dict.concised.moe.edu.tw/dictView.jsp?ID=13479&la=0&powerMode=0) · [菜](https://dict.concised.moe.edu.tw/search.jsp?word=%3D%E8%8F%9C) · [介紹](https://dict.concised.moe.edu.tw/dictView.jsp?ID=22224&q=1).

Khi hai bản từ điển ghi các âm khác nhau cho cùng nghĩa, khóa giữ âm hiển thị theo bản giản biên và cho phép biến thể đã đối chiếu trong bài gõ. Ví dụ, 舒服 chấp nhận `shū fu` bên cạnh `shū fú`, và 差 với nghĩa thiếu về số lượng hay thời gian chấp nhận `chà` bên cạnh `chā`. Với 東西 chỉ đồ vật, thẻ từ dùng `dōng xi`. Trong cụm 買東西, bài gõ cũng chấp nhận `mǎi dōng xī` theo mục từ trong bản tu đính. [舒服](https://dict.concised.moe.edu.tw/dictView.jsp?ID=35270) · [差 trong bản tu đính](https://dict.revised.moe.edu.tw/search.jsp?word=%E5%B7%AE) · [買東西 trong bản tu đính](https://dict.revised.moe.edu.tw/search.jsp?word=%E8%B2%B7%E6%9D%B1%E8%A5%BF).

Âm Hán Việt của 399 chữ và các cách đọc theo cụm được kiểm tra bằng bản Thiều Chửu đã số hóa, dữ liệu Unihan và các mục Hán Việt của Hanzii. Với âm có nhiều cách đọc, lựa chọn theo nghĩa đang học. [Thiều Chửu](https://github.com/catusf/tudien) · [Unihan](https://www.unicode.org/reports/tr38/) · [Từ điển Hán Nôm](https://hvdic.thivien.net/).

Bài 2 dùng 山羊 khi bản dịch gọi cụ thể là dê. Các câu luyện số dân dùng 大約 để thể hiện số làm tròn. [Mục 羊 trong bản giản biên](https://dict.concised.moe.edu.tw/dictView.jsp?ID=42232), [dân số Việt Nam năm 2025](https://www.nso.gov.vn/du-lieu-va-so-lieu-thong-ke/2026/01/thong-cao-bao-chi-ve-tinh-hinh-dan-so-lao-dong-viec-lam-quy-iv-va-nam-2025/), [dân số Đài Loan tháng 10/2026](https://www.moi.gov.tw/News_Content.aspx?n=2&s=342970&sms=9009).

Nghĩa trong thẻ của 叔叔 bao gồm cách xưng hô với nam giới cùng thế hệ và nhỏ tuổi hơn bố. 顆 dùng cho vật dạng hạt hoặc tròn, gồm cả quả như trong 一顆西瓜. 了 trong khóa đọc nhẹ `le` và được giải thích theo sự việc đã xảy ra, tình trạng thay đổi hoặc sắc thái cảm thán. [叔叔](https://dict.concised.moe.edu.tw/dictView.jsp?ID=35367), [顆](https://dict.concised.moe.edu.tw/dictView.jsp?ID=17960), [了 trong tài liệu NAER](https://coct.naer.edu.tw/grammar.jsp?page=3).

### Câu hỏi trên màn hình khóa
* Mỗi câu có một câu dẫn riêng, và câu đó **đáp lại** câu dẫn. Câu dẫn là lời người đối diện, không phải mệnh lệnh làm bài.
* Câu chọn đáp lời tiếng Hoa dùng ba lựa chọn trong `tools/dialogue_choices.json`. Mỗi lựa chọn là ID của một câu tự nhiên cùng bài, hoặc ID kèm `:lead` để lấy câu dẫn của nó. Đọc câu dẫn và cả bốn lựa chọn khi ẩn bản dịch để đảm bảo chỉ câu đích trả lời đúng người, sự vật, thời điểm và ý định. Khi câu dẫn còn mở, bổ sung dữ kiện hoặc đổi các lựa chọn cùng trả lời được câu hỏi.
* Bài đọc và nghe chọn nghĩa dùng bản dịch của chính các lựa chọn đã duyệt. Thẻ đọc từ dùng nghĩa của các từ nhiễu đã soạn, kể cả khi trong bài có những từ đồng nghĩa.
* Câu chọn tiếng Anh dùng lựa chọn đã soạn cùng câu dẫn. Câu chọn từ, câu tự thêm và bài điền, gõ chữ Hán hoặc xếp chữ giữ nghĩa tiếng Việt làm đề bài. Sau khi chấm, Mean bật tắt bản dịch trong phần xem đáp án.
* Chỗ điền tiếng Hoa được gõ bằng chữ phồn thể. Chọn một cụm có nghĩa hoàn chỉnh như cụm danh từ, động từ và tân ngữ, hoặc mệnh đề. Giữ nguyên ranh giới từ.
* Nghĩa tiếng Việt và câu tiếng Anh nói đúng cùng một ý, không thêm không bớt; tiếng Anh tự nhiên, không dịch sát kiểu Trung.
* Mỗi câu có một nhiệm vụ chuyển đổi bằng tiếng Việt.
* Câu sai không đứng một mình: sau khi sửa phải chạy lại bộ kiểm tra và đọc lại cả bốn lựa chọn.
* Ghi chú cách dùng ngắn, không chứa ký hiệu mẫu câu (`+`, `…`).

### Không được đổi
* **`id` luôn liên tục** trong mỗi nhóm (`xxx_001`, `xxx_002`, …, không có chỗ trống). Mỗi lần thêm hoặc xóa câu, đánh số lại ngay (xóa dòng câu khỏi script sinh, không để `null`) và đổi theo cả khóa trong `tools/curriculum_questions.mjs` và `situations` của hồ sơ bài. Chủ dự án đã nói không cần giữ tiến độ học của các câu đổi id: đúng và chính xác quan trọng hơn. Lưu bảng cũ → mới vào `docs/id_renumbering_<ngày>.json` khi có thay đổi lớn.
* Nhóm mới đặt tiền tố riêng theo bài, ví dụ `b03a`, `b03b`.

## 3. Quy trình thêm một bài

1. Đọc PDF: `python tools/extract_pdf.py "<file>.pdf"`. Mở xem cả các trang hình (hoạt động, bài tập): chữ trong hình không được trích ra.
2. Viết `tools/lessons/bai_NN.json` **trước khi** soạn câu: từ vựng, ngữ pháp, tình huống.
3. Soạn câu trong `tools/generate_beginner_curriculum.mjs`; câu dẫn và cụm điền trong `tools/curriculum_questions.mjs`; chữ mới thêm vào `tools/pinyin.mjs`; từ ghép mới thêm vào `WORDS` của script sinh.
4. Thêm id các câu vào `situations`.
5. Chạy `node tools/generate_beginner_curriculum.mjs`. Script chạy bộ kiểm tra và trả mã lỗi nếu bài nào chưa đạt.
6. Đọc từng câu của mỗi nhóm mới: `node tools/check_lessons.mjs --print <id nhóm>`. Đọc bốn lựa chọn với nghĩa tiếng Việt để loại các cách diễn đạt tương đương.
7. Tạo lại gói âm thanh nếu câu hoặc pinyin thay đổi. Sau đó chạy `./gradlew :app:testDebugUnitTest`.
8. Cập nhật số câu trong `LEARNING_CONTENT.md` và `TRADITIONAL_CHINESE_CURRICULUM.md`.

Lưu ý khi test: không quá 7% câu có cùng một liên từ (`所以`, `但是`, `因為`, `如果`); bài dạy liên từ phải chú ý giới hạn này.

## 3b. Thẻ từ (tự sinh)

Script `node tools/generate_beginner_curriculum.mjs` sinh thẻ nhận mặt chữ và thẻ gõ pinyin từ `vocabulary` và `supplementalVocabulary` trong `bai_NN.json`. Ứng dụng xen kẽ thẻ từ với câu mẫu. Thẻ pinyin của một từ được đưa vào lượt học sau khi làm đúng thẻ nhận mặt chữ. Hạn mức ngày tính từ và câu mới. Khi thêm bài mới:

* Ghi thứ tự từ cốt lõi và thứ cấp trong `wordPriority.core` và `wordPriority.secondary`. Cả hai danh sách dùng các từ được giới thiệu trong bài đó. Các từ còn lại giữ thứ tự nguồn. Thay đổi thứ tự học ở `wordPriority` để giữ ID tiến độ.
* Từ nào có hai nghĩa dễ nhầm (二/兩, 日/天) thì thêm nghĩa phân biệt vào `MEANING` và cặp đó vào `TWINS` trong script sinh.
* Từ chỉ đứng cạnh từ cùng loại: thêm từ mới vào nhóm của nó trong `CLASSES`.
* Nghĩa của hai từ cùng bài không được trùng nhau (có test).
* Thẻ nhận mặt chữ **luôn hiện nghĩa tiếng Việt** của từ (đó là câu hỏi), đề là "Pick the word", không hiện nhãn loại; nút Meaning không có, chỉ có nút Pin. Nghĩa viết gọn, một từ hoặc cụm ngắn.
* Đáp án sai của thẻ từ là từ cùng loại, không phải từ đồng nghĩa với đáp án.
* Từ nào không có đủ chỗ trong câu thì ghi vào `cardOnlyVocabulary` của bài (kèm `cardOnlyReason`): chỉ học bằng thẻ, bộ kiểm tra không đòi câu cho từ đó.

Mỗi chữ trong `tools/lessons/han_characters.json` có âm Hán Việt, số bộ thủ, mô tả các thành phần theo vị trí và một mẹo nhớ tiếng Việt (`mnemonic`). Mẹo dùng hình chữ phồn thể hiện nay và nghĩa trong bài để tạo một cảnh dễ hình dung. Nhãn **Memory aid** báo cho người học đây là liên tưởng. Ví dụ, có thể nhớ 問 bằng cảnh ghé miệng 口 vào cửa 門 để hỏi. Tư liệu chữ cổ ghi 門 gợi âm. [Hán ngữ đa công năng tự khố của Đại học Trung Văn Hồng Kông](https://humanum.arts.cuhk.edu.hk/Lexis/lexi-mf/search.php?word=%E5%95%8F).

Trong câu hỏi của khóa, 什 đọc Hán Việt là *thậm* theo mục 什麼 của từ điển Trần Văn Chánh. Vì vậy 什麼 là *thậm ma* và 為什麼 là *vị thậm ma*. [Mục 什 trong Từ điển Hán Nôm](https://hvdic.thivien.net/whv/%E4%BB%80).

Lượt rà soát ngày 05/12/2026 đã tra 399 mục chữ phồn thể trên Hanzii, bao phủ 405 từ và cụm từ của khóa. Mẹo trong app được viết bằng lời mới dựa trên hình chữ và nghĩa đang học. Mục công khai của 媽 và 瑪 cung cấp thông tin cấu tạo. Mẹo cho hai chữ này dùng cặp thành phần 女 và 馬, 玉 và 馬 theo dạng chữ trong khóa. [Hướng dẫn Hanzii](https://hanzii.net/other/help/?hl=vi) · [Mục 媽](https://hanzii.net/search/kanji/%E5%AA%BD?hl=vi) · [Mục 瑪](https://hanzii.net/search/kanji/%E7%91%AA?hl=vi).

Khi mục Hanzii và CNS11643 dùng cách xếp bộ hoặc đếm nét khác nhau, khóa học theo chuẩn Đài Loan. Chẳng hạn, 視 được xếp bộ 見 trong CNS11643 và vẫn có 礻 bên trái. Với 服, khóa hiển thị bộ, dạng nhìn thấy ở bên trái và các phần bên phải theo dữ liệu Đài Loan. [Mục 視 trên Hanzii](https://hanzii.net/search/kanji/%E8%A6%96?hl=vi) · [Mục 服 trên Hanzii](https://hanzii.net/search/kanji/%E6%9C%8D?hl=vi) · [Dữ liệu CNS11643](https://data.gov.tw/dataset/5961).

Sau khi chấm câu hỏi từ vựng, thẻ mở mặt ôn tập ngay trong bài. Mặt này hiện chữ, pinyin, nghĩa, Hán Việt, bộ thủ, cấu tạo, mẹo nhớ và nút nghe khi có thông tin tương ứng. **See question** mở lại câu đã chấm, **Review word** trở về mặt ôn tập. Người học có thể chọn **Next** ngay.

## 3c. Giao diện (áp dụng khi sửa màn hình học)

* Giao diện chỉ có **tiếng Anh**: không thêm `values-vi` hay bản dịch giao diện nào khác, không đặt khóa `vi` trong tiêu đề nhóm của manifest. Tiếng Việt chỉ là nghĩa và ghi chú của nội dung học.
* Chữ trên giao diện **càng ngắn càng dễ hiểu**: ví dụ "3 pauses left", không "3 pauses left today". Không đặt một nhãn mà người học không biết nó chỉ cái gì.
* Hai nút gợi ý nằm ở **hàng đầu** của thẻ, ở góc phải, nhãn "Mean" và "Pin", cùng chiều rộng cố định. Nút Pinyin có ở mọi dạng hiện chữ Hán trừ dạng gõ pinyin và nghe (sẽ lộ đáp án).
* Tiêu đề của một mục không được bị cắt bằng "…".
* Chữ, khoảng cách, bo góc, độ mờ lấy từ theme, `dimens.xml` và các `*Constants`, không đặt số rời.
* Sửa giao diện xong phải chạy lint và đọc kết quả thật; mọi cảnh báo phải được sửa, không tắt bằng `tools:ignore`. Chỉ các cảnh báo "có bản thư viện mới hơn" được để lại, vì nâng cấp cần kiểm tra riêng.

## 4. Mức độ bảo đảm

| Máy kiểm tra được | Phải đọc bằng mắt | Chưa có |
|---|---|---|
| Cỡ bài, từ có đủ, chữ chưa học, điểm ngữ pháp đủ số câu, cấu trúc bài sau, lượng từ trong bảng, tình huống có câu, chỗ điền không cắt từ, pinyin đúng hình thức | Câu đúng ngữ pháp và tự nhiên, đúng một đáp án, đúng cách dùng Đài Loan, dịch khớp | Người bản xứ rà soát |

Bộ kiểm tra có tự thử: `node tools/check_lessons.mjs --selftest`.

## 5. Phân bổ bài

Cả năm bài dùng chung bộ kiểm tra và đều phải đạt. **Câu mới đi lần lượt theo bài** (chủ dự án chọn ngày 2026-12-03): hết câu của bài 1 mới sang bài 2, và các nhóm trong cùng một bài thay phiên nhau để mỗi ngày có nhiều kiểu ngữ pháp. Số bài của mỗi nhóm lấy từ trường `lesson` trong manifest, do script sinh tạo từ danh sách `categories` của `tools/lessons/bai_NN.json`: nhóm không thuộc bài nào làm script báo lỗi. Thẻ từ cũng đi theo bài. Xem [bảng phân bổ](TRADITIONAL_CHINESE_CURRICULUM.md).
