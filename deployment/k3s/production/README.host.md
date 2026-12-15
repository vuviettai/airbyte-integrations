# Airbyte directly on host (k3s, no nested docker)

`Makefile` dùng **kind** và `Makefile.k3d` dùng **k3d**: cả hai đều tạo một
Kubernetes node chạy *bên trong* một container Docker (`<cluster>-control-plane`),
rồi pod của Airbyte lại chạy containerd *bên trong* container đó — một lớp
lồng nhau ("docker trong docker").

`Makefile.host` bỏ lớp đó: **k3s** cài trực tiếp lên host Linux như một
systemd service (`k3s.service`), không qua Docker. Pod vẫn chạy trong
container (containerd), nhưng chỉ còn đúng một lớp. Bonus: k3s tự khởi động
lại sau khi reboot host, không cần nhớ start container.

**Yêu cầu:** host Linux thật (VPS/bare-metal), có `sudo`, đã cài `kubectl`
(k3s tự cài `kubectl` không kèm theo - dùng bản chuẩn từ distro hoặc script
riêng), `envsubst` (gói `gettext-base`/`gettext`). `helm` có thể để
`make -f Makefile.host install-deps` tự cài (script chính thức từ
helm.sh) nếu chưa có.

## Đưa bộ file này lên host khác

Nếu đang soạn ở máy dev và cần đẩy lên một host khác (chỉ có ssh/scp, không
có git/rsync):

```bash
REMOTE=live-ioc-th REMOTE_PATH=~/ioc/airbyte ./sync-to-host.sh
```

Script này đóng gói 7 file (install-k3s.sh, Makefile.host, values-host.yaml,
nginx-*-host.yaml, README.host.md, .env.example) vào tar.gz → scp lên remote
→ giải nén bằng `tar` (không phụ thuộc `zip`/`unzip`, chỉ cần `tar` có sẵn
trên mọi Linux). **`.env` thật (chứa mật khẩu Postgres) không bao giờ được
đóng gói/gửi đi** — bạn tạo nó trực tiếp trên host đích ở bước dưới.

## Quick start (chạy trên chính host sẽ cài Airbyte)

```bash
cp .env.example .env      # rồi sửa các giá trị thật, xem chi tiết bên dưới
make -f Makefile.host start
```

Việc này sẽ: cài helm nếu thiếu → cài k3s → chờ node Ready → render values từ
`.env` → `helm upgrade --install` Airbyte → deploy api-egress gateway.

## Từng bước

```bash
make -f Makefile.host install-deps    # 1 lần, cài helm nếu chưa có (cần sudo)
make -f Makefile.host install-k3s     # 1 lần, cần sudo
make -f Makefile.host host-ip         # xem IP pod sẽ dùng để gọi ra host
make -f Makefile.host install         # render .env -> values-host.rendered.yaml, helm install (tự chạy fixup-minio + expose-server)
make -f Makefile.host deploy-api-egress
make -f Makefile.host status
```

## Truy cập UI

Chart 2.2.0 có `webapp.enabled: false` mặc định — UI được phục vụ trực tiếp từ
`airbyte-server:8001` (không phải service `airbyte-webapp` riêng như các bản
cũ).

- **Từ chính host** (nhanh, tạm thời): `make -f Makefile.host port-forward`
  → `http://localhost:8000`. Chỉ nghe trên `127.0.0.1`, mất kết nối khi đóng
  terminal.
- **Từ mạng nội bộ** (ổn định, không cần giữ phiên): `make install` đã tự
  `kubectl apply -f expose-server-host.yaml` — một NodePort Service riêng
  (nằm ngoài helm release, không bị `helm upgrade` đụng vào) trỏ thẳng vào
  `airbyte-server`. Truy cập `http://<IP host>:30800` từ bất kỳ máy nào cùng
  mạng nội bộ (dùng `make host-ip` để lấy IP). Chạy tay
  `make -f Makefile.host expose-server` nếu cần tạo lại.

## Cấu hình kết nối Postgres (`.env`)

Toàn bộ thông số kết nối Postgres nằm trong `.env` (copy từ `.env.example`),
**không** sửa trực tiếp trong `values-host.yaml` — file đó chỉ là template
dùng `${BIẾN}`, được `make install` render qua `envsubst` thành
`values-host.rendered.yaml` trước khi `helm install`.

| Biến trong `.env` | Ý nghĩa |
|---|---|
| `PG_HOST` | Địa chỉ Postgres. Để trống = tự dò IP của chính host này (`hostname -I`) — dùng khi Postgres chạy chung máy với k3s. |
| `PG_PORT` | Cổng Postgres, mặc định `5432`. |
| `PG_DB_NAME` | Database chứa dữ liệu của Airbyte — **phải tồn tại sẵn**, Airbyte không tự tạo. |
| `PG_USER` / `PG_PASSWORD` | User/password Postgres. User này cần quyền `CREATEDB` — Temporal tự tạo 2 database `temporal` và `temporal_visibility` bằng chính user này khi khởi động lần đầu. |
| `PG_TLS_ENABLED` / `PG_TLS_DISABLE_HOST_VERIFICATION` | Chart tự động **bật TLS cho kết nối của Temporal** bất cứ khi nào `global.database.type=external`, bất kể Postgres có hỗ trợ TLS hay không. Để `false`/`true` (mặc định) nếu Postgres không có TLS; đổi lại nếu Postgres của bạn có bật TLS. |
| `COOKIE_SECURE` | Chart mặc định đánh dấu cookie đăng nhập/session là `Secure`, trình duyệt sẽ **âm thầm không lưu/không gửi** cookie đó khi truy cập qua HTTP thường (đúng tình huống ở đây: port-forward hoặc qua api-egress đều là HTTP, chưa có TLS) — hậu quả là đăng nhập xong bị đá về lại trang login. Để `false` (mặc định) cho tới khi có reverse proxy HTTPS thật đứng trước Airbyte, lúc đó đổi lại `true`. |

Vì k3s chạy pod trong network riêng của flannel (không phải netns của host),
`localhost`/`127.0.0.1` bên trong pod **không phải** là máy host — đó là lý
do cần `PG_HOST` là IP thật. Đảm bảo Postgres lắng nghe trên IP đó (không
chỉ `127.0.0.1`) và firewall cho phép traffic từ dải IP pod của k3s (mặc
định `10.42.0.0/16`) tới cổng Postgres.

## Gỡ bỏ

```bash
make -f Makefile.host uninstall       # gỡ Airbyte, giữ k3s
make -f Makefile.host uninstall-k3s   # gỡ hẳn k3s khỏi host
```


cat <<'EOF'
echo "KUBECONFIG=[$KUBECONFIG]"
head -3 ~/.kube/config
kubectl --kubeconfig ~/.kube/config get nodes
EOF
