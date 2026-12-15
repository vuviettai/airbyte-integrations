# destination-outbound-api (0.2.0)

Destination Airbyte đẩy bản ghi ra **một hoặc nhiều API HTTP** (fan-out) và giữ **sổ giao nhận** theo từng
đích × bản ghi, có retry. Ghép với một source DB chuẩn (`source-postgres`, `source-mysql`…) đọc bảng/view cần đẩy.

Hai cách dùng chính:

| Nhu cầu | Source đọc gì | Target |
|---|---|---|
| Gửi hồ sơ tới hệ thống nhận (thay phần *send* của orchestrator job) | view có `id` + cột payload dựng sẵn (JSON/XML đã ký) | 1 target `SINGLE`/`BATCH`, `body_type` TEXT hoặc JSON |
| Báo trạng thái về CSDL nguồn: **trạng thái gửi C12**, **kết quả làm sạch C06** (thay fan-out dispatcher) | view kết quả: `id`, `status`, `message`, `source`… | mỗi hệ thống nguồn 1 target, phân theo `route_values` |

## Cách hoạt động

1. Mỗi bản ghi → *item*: `id` (`record.id_field`), `status` SUCCESS/FAILED (`record.status_field` so với
   `success_values`; không cấu hình = luôn SUCCESS), `message`, `payload`, mọi cột khác đọc được qua `{{record.<cột>}}`.
2. Item đi tới **mọi target nhận nó**: `streams` (rỗng = mọi stream) và `route_values` so với `record.route_field`.
   Item không khớp target nào được đếm `unrouted` và cảnh báo trong log.
3. **Dedupe**: item đã có trong sổ với cùng hash nội dung (SUCCESS / REJECTED / RETRY / GAVE_UP) thì bỏ qua. Bản ghi
   thay đổi (sửa dữ liệu, đổi trạng thái) thì gửi lại. Cột như thời điểm trích xuất loại khỏi hash bằng `hash_exclude_fields`.
4. Gửi theo `mode`: `BATCH` (tối đa `max_items`/request), `GROUP_BY_STATUS` (mỗi trạng thái 1 request — kiểu
   `{ids, trangthai}`), `SINGLE` (1 bản ghi/request; URL được dùng `{{id}}`).
5. Phán quyết response: 2xx + (`success_path` khớp `success_values` nếu có) → **SUCCESS**; mã trong `retry_on_http`
   (mặc định 408,425,429,5xx), 401/403, lỗi mạng → **RETRY**; 4xx khác → **REJECTED**; 2xx mà `success_path` nói không
   → RETRY hoặc REJECTED theo `on_business_failure`.
6. RETRY lưu cả item, `next_retry_at` lùi dần (`retry_base_seconds` × 2^n, trần `retry_max_seconds`). **Đầu mỗi sync**
   gửi lại các item đến hạn (tối đa `retry_pass_limit`); quá `max_attempts` → **GAVE_UP**.
7. Mỗi lô `batch_records` bản ghi được gửi **và ghi sổ xong** mới trả về cho Airbyte checkpoint → crash giữa chừng chỉ
   đọc lại lô đang dở (đã gửi thì dedupe bỏ qua).

Lỗi giao nhận **không làm fail sync** — sổ giao nhận là danh sách việc cần theo dõi.

## Bảng theo dõi (tạo tự động trong `tracking_database`)

- `<table>` (mặc định `outbound_delivery`), khóa `(target, stream, record_key)`: `status`, `attempts`, `http_status`,
  `last_error`, `receipt` (vd. MaTiepNhan qua `receipt_path`), `next_retry_at`, `item_json`, thời điểm lần đầu/cuối/giao thành công.
- `<table>_call`: mỗi request 1 dòng — số item, kết quả, mã HTTP, lỗi, `rejected_count`, thời gian; body request
  chỉ lưu khi `log_request_bodies=true` (có thể chứa dữ liệu cá nhân).

Thao tác vận hành thường gặp:

```sql
-- Tình hình theo đích
select target, status, count(*) from outbound_delivery group by 1, 2 order by 1, 2;
-- Gửi lại các bản ghi đã GAVE_UP sau khi bên nhận sửa xong (sync kế tiếp sẽ gửi)
update outbound_delivery set status = 'RETRY', attempts = 0, next_retry_at = now()
 where target = 'cbccvc' and status = 'GAVE_UP';
-- Ép gửi lại 1 bản ghi đã SUCCESS/REJECTED: xóa dòng sổ rồi để source đọc lại bản ghi
delete from outbound_delivery where target = 'nkt' and record_key = '123';
```

## Template

Body là JSON; chuỗi **chỉ gồm một placeholder** được thay bằng giá trị có kiểu: `"{{ids}}"` → mảng,
`"{{status|number}}"` → số, `"{{payload|json}}"` → JSON, `"{{x|string}}"` → chuỗi; thiếu giá trị → `null`.
Placeholder nằm trong chuỗi dài hơn thì thay dạng text (`"Lỗi: {{message}}"`). `body_type: TEXT` (chỉ `SINGLE`) thay
text toàn bộ — `{{payload}}` gửi nguyên payload (XML).

| Biến | Ý nghĩa |
|---|---|
| `items`, `items.SUCCESS`, `items.FAILED` | mảng item render bằng `item` / `item_success` / `item_failed` (không có template → mảng id) |
| `ids`, `count`, `target` | mảng id của request, số item, tên target |
| `status` | `GROUP_BY_STATUS`/`SINGLE`: trạng thái đã đổi qua `status_success_value` / `status_failed_value` |
| `id`, `message`, `payload`, `stream`, `record.<cột>` | trong `item*` hoặc mode `SINGLE` |

## Ví dụ cấu hình (khối `targets[]`)

Source dùng chung cho C12: view `v_c12_status(id, status, message, source)` — `status` lấy từ ledger gửi
(`SUCCESS` / `FAILED`/`REJECTED`), `source` = hệ thống nguồn. `record`:
`{"id_field": "id", "status_field": "status", "message_field": "message", "route_field": "source"}`.

**ATTP** — login lấy token, ≤100 item, tách thành công / lỗi:
```json
{"name": "attp", "url": "https://attp.../api/ttdl-byt/v1/data/update-status", "route_values": ["ATTP"],
 "auth": {"type": "LOGIN", "login_url": "https://attp.../api/auth/login", "login_body": "{\"username\":\"..\",\"password\":\"..\"}"},
 "body": "{\"successItems\": \"{{items.SUCCESS}}\", \"failedItems\": \"{{items.FAILED}}\"}",
 "item_success": "{\"id\": \"{{id}}\"}", "item_failed": "{\"id\": \"{{id}}\", \"errorMessage\": \"{{message}}\"}",
 "max_items": 100, "rejected_count_path": "failedCount"}
```

**CBCCVC** — mỗi trạng thái 1 request; trả 200 kèm `Succeeded=false` được coi là chưa thành công:
```json
{"name": "cbccvc", "url": "https://cbccvc.../api/integrate/v1/update-status", "route_values": ["CBCCVC"],
 "mode": "GROUP_BY_STATUS", "status_success_value": "C12_SUCCESS", "status_failed_value": "C12_FAILED",
 "body": "{\"ids\": \"{{ids}}\", \"trangthaiDongbo\": \"{{status}}\"}", "success_path": "Succeeded"}
```
Kết quả C06 cùng hệ thống: URL `/update-status-c06`, body `{"ids": "{{ids}}", "TrangthaiC06": "{{status}}"}`.

**NKT** — 1 bản ghi/request, `TrangThai` là số:
```json
{"name": "nkt", "url": "https://nkt.../api/integrate/v1/update-status.mark", "route_values": ["NKT"], "mode": "SINGLE",
 "status_success_value": "1", "status_failed_value": "0",
 "body": "{\"Id\": \"{{id}}\", \"TrangThai\": \"{{status|number}}\"}", "success_path": "Succeeded"}
```
`success_path` so khớp tên khóa không phân biệt hoa thường (`succeeded` cũng nhận).

**Tiêm chủng (vncdc) — kết quả làm sạch C06**, source `v_c06_clean(id, status, message, cccd…)`, `success_values: ["CLEAN"]`:
```json
{"name": "vncdc_c06", "url": "https://vncdc.../c12/hoso/nhanketqualamsach", "streams": ["c06_clean"],
 "body": "{\"data\": \"{{items}}\"}",
 "item": "{\"maYeuCau\": \"{{id}}\", \"ketQua\": \"{{status}}\", \"loi\": \"{{message}}\", \"cccd\": \"{{record.cccd}}\"}",
 "status_success_value": "CLEAN", "status_failed_value": "GAVE_UP"}
```

**Gửi hồ sơ XML đã ký** (payload dựng sẵn ở cột `payload`), giữ mã tiếp nhận:
```json
{"name": "byt_c12", "url": "https://.../tiepnhan", "mode": "SINGLE", "body_type": "TEXT",
 "content_type": "application/xml", "body": "{{payload}}",
 "success_path": "Succeeded", "receipt_path": "MaTiepNhan", "on_business_failure": "REJECTED"}
```

Bản đầy đủ chạy được (5 target, 3 stream): [scripts/e2e/config.json](scripts/e2e/config.json).

## So với orchestrator job của data-gate

| Orchestrator (DocEngine / dispatcher) | Connector |
|---|---|
| lịch chạy, cursor/SeqTracker | lịch của Connection + state incremental của source |
| send lane, nhiều luồng | `max_in_flight` mỗi target, batch theo `max_items` |
| ledger delivered / delivery_retry, backoff, drop sau N lần | `outbound_delivery` RETRY → GAVE_UP, backoff mũ, retry pass |
| job_run_record | `outbound_delivery_call` + log sync Airbyte |
| fan-out C12 sent / C06 clean theo family/handler viết tay | 1 target cấu hình / hệ thống nguồn, `route_values` |
| login/token từng hệ thống viết code | `auth` NONE / BEARER / LOGIN (cache, tự login lại khi 401/403) |

**Chưa thay được**: render XML theo mapping-engine và **ký số HSM** — connector chỉ gửi payload có sẵn. Payload phải được
dựng/ký ở bước trước (view/bảng do pipeline khác ghi) cho tới khi có quyết định về render/sign. Ngoài ra: sync Airbyte
khởi động mất vài phút, không có ưu tiên giữa các Connection, theo dõi từng bản ghi qua bảng sổ chứ không qua UI Airbyte.

## Build & kiểm thử

```bash
# từ gốc monorepo airbyte (JDK 21)
./gradlew :airbyte-integrations:connectors:destination-outbound-api:test          # 18 unit test
./gradlew :airbyte-integrations:connectors:destination-outbound-api:installDist

# e2e: mock-api (byt/mock-api, :18089) + Postgres tạm làm sổ
docker run -d --name outbound-e2e-pg -e POSTGRES_PASSWORD=e2e -e POSTGRES_DB=track -p 15499:5432 postgres:16-alpine
scripts/e2e/run.sh check && scripts/e2e/run.sh write
docker exec outbound-e2e-pg psql -U postgres -d track -c "select target, record_key, status, attempts from outbound_delivery"

scripts/build-image.sh   # image docker (mặc định linux/amd64)
```

Fixture e2e: `RETRY_ME` trong payload → mock trả 503, `REJECT_ME` → 200 + `Succeeded=false`; chạy `write` lần 2 sau vài
giây để thấy dedupe + retry pass → GAVE_UP (`max_attempts: 2`). Lỗi nghiệp vụ/HTTP cho từng hệ thống nguồn tạo bằng
`mockctl.sh fault <system> business|http500|auth|slow|reset`.

## Nâng cấp từ 0.1.0

Cấu hình đổi hoàn toàn: khối `api{}` thay bằng `record{}` + `targets[]` + `delivery{}`; bảng sổ mặc định đổi từ
`outbound_sync_log` sang `outbound_delivery` (bảng cũ không bị đụng tới). 0.1.0 chưa có connection nào dùng.
