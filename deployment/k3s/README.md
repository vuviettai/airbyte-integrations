# Airbyte trên Kubernetes (local hoặc production)

Một `Makefile` duy nhất, hai loại cluster khác nhau — vì k3s thật (chạy như
systemd service) chỉ chạy trên Linux, không chạy được trên macOS/Windows, và
local dev cũng không cần một Postgres "thật" ở ngoài:

| `DEPLOY_ENV` | Cluster | Postgres | Cần sudo? |
|---|---|---|---|
| `local` | `make local` tự tạo cluster **k3d** (Kubernetes chạy trong Docker — chạy tốt trên macOS) | `postgresql` subchart có sẵn trong Helm chart Airbyte — chạy như 1 pod ngay trong cluster (`values.local.yaml`), không cấu hình gì thêm | Không |
| `production` | `make production` tự cài **k3s thật** thẳng lên host Linux (cùng cơ chế `production/Makefile.host` — bản đã chạy ổn định) | Postgres có sẵn ở server ngoài, cấu hình qua `PG_*` trong `.env` (`values.template.yaml` render bằng `envsubst`) | Có (cài helm + k3s) |

Từ bước cài cluster xong trở đi, mọi thứ dùng chung một target: `install`
tự chọn `values.local.yaml` (local) hay render `values.template.yaml` thành
`values.rendered.yaml` (production) rồi `helm upgrade --install` — cùng
`status`, `logs-*`, `port-forward`, ... cho cả hai.

**Yêu cầu cho `local`:** Docker Desktop (hoặc daemon Docker tương đương) và
`k3d` (`brew install k3d` trên macOS).

**Yêu cầu cho `production`:** host Linux thật (VPS/bare-metal, có `sudo`).
Nếu soạn `.env`/values trên máy dev rồi đẩy lên host khác, tham khảo
`production/sync-to-host.sh`.

## Quick start

Local dev (macOS/Linux, không cần sudo, không cần cài Postgres gì cả):

```bash
make local                 # cp .env.dev -> .env (nếu chưa có) + tạo k3d cluster (map sẵn port 30800) + install
```

Xong là vào thẳng `http://localhost:30800` — k3d map port này ra host ngay
lúc tạo cluster nên không cần giữ `port-forward` như trước.

Production (Postgres ở server ngoài, cần sudo để cài helm + k3s):

```bash
cp .env.example .env      # sửa DEPLOY_ENV=production, điền PG_HOST/PG_USER/PG_PASSWORD thật
make production            # install-deps + install-k3s (sudo) + install
```

Đổi qua lại giữa 2 môi trường chỉ cần sửa `.env` rồi `make install` lại —
không cần đổi gì trong `Makefile`.

## Các lệnh chính

```bash
make local               # (lần đầu) cp .env.dev -> .env + k3d cluster (map port 30800) + install, không sudo
make production          # (lần đầu, cần .env production đã điền sẵn) install-deps + install-k3s (sudo) + install
make local-cluster-up    # chỉ tạo k3d cluster, không deploy Airbyte
make local-cluster-down  # xoá k3d cluster (mất luôn data Postgres bundled)
make install-deps        # cài helm nếu thiếu (production, cần sudo)
make install-k3s         # cài k3s lên host (production, cần sudo)
make host-ip             # xem IP pod dùng để gọi ra host (production, khi PG_HOST để trống)
make install             # local: values.local.yaml. production: render .env -> values.rendered.yaml. helm install/upgrade
make credentials         # xem mật khẩu admin tự sinh
make logs-postgresql     # (local) xem log pod Postgres bundled
make uninstall           # gỡ Airbyte (giữ nguyên cluster)
```

## Truy cập UI

Cả 2 môi trường đều dùng chung cơ chế: `make install` tự
`kubectl apply -f expose-server.yaml` (NodePort :30800 trỏ vào
`airbyte-server`) — không cần giữ phiên `port-forward`.

- **Local (k3d):** `local-cluster-up` tạo cluster với port map sẵn
  `30800:30800@loadbalancer` → `http://localhost:30800`.
- **Production (k3s thật trên host):** NodePort nghe trực tiếp trên IP host
  → `http://<IP host>:30800` từ mạng nội bộ (`make host-ip` để lấy IP).

`make port-forward` vẫn còn nếu cần debug nhanh (`http://localhost:8000`),
nhưng không bắt buộc nữa.

## Ghi chú

- Local dùng Postgres **bundled trong chart** (subchart `postgresql`, chạy
  như 1 pod tên `airbyte-db-0`) — không có external DB nào để cấu hình, nên
  tránh hẳn được vấn đề networking (`host.k3d.internal`, `hostname -I`,
  ...). Muốn xem/kết nối trực tiếp DB này thì
  `kubectl port-forward svc/airbyte-db-svc 5432:5432 -n airbyte`.
- MinIO: `quay.io/minio/minio` (và `docker.io/minio/minio`) đã bị MinIO khoá
  anonymous pull từ 24/09/2026, ảnh hưởng mọi bản chart bundle MinIO mặc
  định (bao gồm cả `production/`). Đang dùng `docker.io/airbyte/minio` —
  mirror chính chủ Airbyte re-host cùng 1 bản release, cũng là default mới
  của chart 2.3.0 — thay vì mirror cộng đồng, để giữ đúng `mc` CLI cũ mà
  script `create-bucket` của chart cần (`mc config host add`, không phải
  `mc alias set` của bản `mc` mới hơn).
- Production dùng Postgres **external thật** — pod không thấy
  `localhost`/127.0.0.1 của host, phải trỏ `PG_HOST` là IP thật (để trống sẽ
  tự dò bằng `hostname -I`, chỉ chạy được trên Linux).
- `.env.dev` dùng ngay được cho local (chỉ có `DEPLOY_ENV`/`NAMESPACE`/
  `RELEASE_NAME`, không cần `PG_*`); `.env.example` là template cho
  `production`.
- `backup/` chứa các file thuộc cách cài cũ (abctl + kind, DB qua
  `host.docker.internal`), `docker-compose-dbs.yml` (Postgres qua Docker —
  không còn dùng từ khi local chuyển sang bundled Postgres), nginx
  api-egress cũ, và vài file tham khảo không còn được `Makefile` hiện tại
  dùng tới — giữ lại chỉ để đối chiếu.
