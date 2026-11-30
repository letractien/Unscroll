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
* `vocabulary`: mọi từ trong bảng 生詞, viết theo Đài Loan, kèm pinyin và nghĩa.
* `excludedVocabulary` (`word`, `reason`) và `excludedGrammar` (`id`, `reason`): phần cố ý không luyện.
* `grammar`: mỗi điểm ngữ pháp của PDF, kèm `pattern` (biểu thức nhận ra câu dùng điểm đó).
* `situations`: mỗi hội thoại hoặc hoạt động của PDF, kèm id các câu luyện nó.
* `teaches`: id trong `laterStructures` mà từ bài này được phép dùng.
* `legacy`: chỉ dành cho bài 1 và 2 soạn trước khi có rule. Bài mới **không** đặt cờ này.

## 2. Rule

### Cỡ bài
* 35–70 câu mỗi bài: mặc định 5 câu mới mỗi ngày, học trong 7–14 ngày.
* Chia thành 4–7 nhóm, mỗi nhóm 8–10 câu. Mỗi nhóm bám một tình huống hoặc một điểm ngữ pháp.

### 1. Ngữ pháp
* Mỗi điểm ngữ pháp của PDF có ít nhất **3 câu để học**: nên có khẳng định, phủ định và câu hỏi khi cấu trúc cho phép.
* Không dùng cấu trúc của bài sau (`了`, `把` xử trí, `被`, `過`, `著`, `比`, `因為/所以`, `如果`).
* Lượng từ đúng theo bảng `measureWords`. Danh từ mới thì thêm vào bảng, tra từ điển Bộ Giáo dục Đài Loan.
* Đáp án sai không được dùng một lượng từ khác cũng đúng.

### 2. Từ mới
* Mỗi từ trong bảng 生詞 xuất hiện trong ít nhất **1 câu để học** và **2 câu** của bài (tính cả câu dẫn).
* Câu, câu dẫn và đáp án sai chỉ dùng chữ đã học ở bài này hoặc bài trước, cộng các từ chức năng trong `shared.json`. Cần thêm từ ngoài PDF thì thêm vào `vocabulary` của bài để người học thấy nó là từ mới.

### 3. Tình huống
* Mỗi hội thoại, bài khóa, hoạt động của PDF là một tình huống với ít nhất **3 câu**.
* Mỗi câu thuộc ít nhất một tình huống.
* Câu phải là câu người Đài Loan nói được trong tình huống đó. Bài tập tính toán hay đọc số chỉ dùng khi không còn cách nào khác để luyện ngữ pháp, và ghi lại trong hồ sơ.

### Ngôn ngữ Đài Loan
* Phồn thể theo cách dùng Đài Loan, kể cả khi PDF viết khác: `辭典` (không `詞典`), `沒關係`, `號`, `豬`, `河內`.
* Tra [重編國語辭典](https://dict.revised.moe.edu.tw/) khi nghi ngờ. Ghi rõ phần nào chưa tra.
* Pinyin có dấu thanh, mỗi chữ một âm tiết. `一` và `不` ghi theo biến điệu; âm đọc theo Đài Loan (`和` hàn, `期` qí).
* Đã chọn giữ theo PDF: `姐姐`, `護士`.

### Câu hỏi trên màn hình khóa
* Mỗi câu có một câu dẫn riêng, và câu đó **đáp lại** câu dẫn. Câu dẫn là lời người đối diện, không phải mệnh lệnh làm bài.
* Đúng **một** đáp án, **kể cả khi tắt dịch nghĩa**: 3 đáp án sai phải sai ngữ pháp, sai người hoặc lạc đề, không phải một câu trả lời khác cũng đúng.
* Chỗ điền là một cụm có nghĩa (cụm danh từ, động từ + tân ngữ, mệnh đề), không cắt giữa từ; 3 cụm sai là bản lỗi của chính cụm đó.
* Nghĩa tiếng Việt và câu tiếng Anh nói đúng cùng một ý, không thêm không bớt; tiếng Anh tự nhiên, không dịch sát kiểu Trung.
* Mỗi câu có một nhiệm vụ chuyển đổi bằng tiếng Việt.

### Không được đổi
* `id` của câu đã phát hành không đổi, không dùng lại: tiến độ học lưu theo `id`.
* Nhóm mới đặt tiền tố riêng theo bài, ví dụ `b03a`, `b03b`.

## 3. Quy trình thêm một bài

1. Đọc PDF: `python tools/extract_pdf.py "<file>.pdf"`. Mở xem cả các trang hình (hoạt động, bài tập): chữ trong hình không được trích ra.
2. Viết `tools/lessons/bai_NN.json` **trước khi** soạn câu: từ vựng, ngữ pháp, tình huống.
3. Soạn câu trong `tools/generate_beginner_curriculum.mjs`; câu dẫn, đáp án sai, chỗ điền trong `tools/curriculum_questions.mjs`; chữ mới thêm vào `tools/pinyin.mjs`; từ ghép mới thêm vào `WORDS` của script sinh.
4. Thêm id các câu vào `situations`.
5. Chạy `node tools/generate_beginner_curriculum.mjs`. Script tự chạy bộ kiểm tra và **báo lỗi** nếu bài mới chưa đạt.
6. Đọc từng câu của mỗi nhóm mới: `node tools/check_lessons.mjs --print <id nhóm>`. Thay từng đáp án sai vào để chắc nó sai.
7. Chạy `./gradlew :app:testDebugUnitTest`.
8. Cập nhật số câu trong `LEARNING_CONTENT.md` và `TRADITIONAL_CHINESE_CURRICULUM.md`.

Lưu ý khi test: không quá 7% câu có cùng một liên từ (`所以`, `但是`, `因為`, `如果`); bài dạy liên từ phải chú ý giới hạn này.

## 4. Mức độ bảo đảm

| Máy kiểm tra được | Phải đọc bằng mắt | Chưa có |
|---|---|---|
| Cỡ bài, từ có đủ, chữ chưa học, điểm ngữ pháp đủ số câu, cấu trúc bài sau, lượng từ trong bảng, tình huống có câu, chỗ điền không cắt từ, pinyin đúng hình thức | Câu đúng ngữ pháp và tự nhiên, đúng một đáp án, đúng cách dùng Đài Loan, dịch khớp | Người bản xứ rà soát |

Bộ kiểm tra có tự thử: `node tools/check_lessons.mjs --selftest`.

## 5. Hiện trạng bài 1 và 2

Soạn trước khi có rule nên chỉ được **báo cáo**, chưa chặn. Chạy `node tools/check_lessons.mjs` để xem danh sách. App **trộn** các nhóm câu, ưu tiên nhóm học ít nhất (chủ dự án chọn giữ như vậy ngày 2026-12-01). Nên "1–2 tuần" là lượng câu mới mà một bài thêm vào, không phải một đợt học riêng của bài đó.
