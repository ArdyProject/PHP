import os, re, shutil, struct, urllib.request

REPO = "https://packages.termux.dev/apt/termux-main"
JNIDIR = "app/src/main/jniLibs/arm64-v8a"
ASSETS_ERRMSG = "app/src/main/assets/mysql_share/english"
TMP = "tmp_pkg"

os.makedirs(JNIDIR, exist_ok=True)
os.makedirs(ASSETS_ERRMSG, exist_ok=True)
os.makedirs(f"{TMP}/extracted", exist_ok=True)

print("Downloading Termux Packages index...")
pkg_index_path = f"{TMP}/Packages"
urllib.request.urlretrieve(f"{REPO}/dists/stable/main/binary-aarch64/Packages", pkg_index_path)

packages = {}
with open(pkg_index_path, "r", encoding="utf-8", errors="ignore") as f:
    cur = {}
    for line in f:
        line = line.rstrip("\n")
        if not line:
            if "Package" in cur:
                packages[cur["Package"]] = cur
            cur = {}
        elif ":" in line and not line.startswith(" "):
            k, v = line.split(":", 1)
            cur[k.strip()] = v.strip()
    if "Package" in cur:
        packages[cur["Package"]] = cur

# Recursively resolve all Depends for php and mariadb
roots = ["php", "mariadb", "mariadb-common"]
resolved = set()
queue = list(roots)

while queue:
    pkg = queue.pop(0)
    if pkg in resolved or pkg not in packages:
        continue
    resolved.add(pkg)
    deps_raw = packages[pkg].get("Depends", "")
    for part in deps_raw.split(","):
        alt = part.split("|")[0].strip()
        dep_name = re.sub(r"\s*\(.*?\)", "", alt).strip()
        if dep_name and dep_name not in resolved:
            queue.append(dep_name)

print(f"Resolved {len(resolved)} packages:", sorted(resolved))

for pkg in sorted(resolved):
    fn = packages[pkg].get("Filename")
    if not fn:
        continue
    deb_path = f"{TMP}/{pkg}.deb"
    urllib.request.urlretrieve(f"{REPO}/{fn}", deb_path)
    os.system(f"cd {TMP} && ar x {pkg}.deb && tar -xf data.tar.* -C extracted/ && rm -f data.tar.* control.tar.* debian-binary")

usr_dir = f"{TMP}/extracted/data/data/com.termux/files/usr"
shutil.copy(f"{usr_dir}/bin/php", f"{JNIDIR}/libphp.so")
shutil.copy(f"{usr_dir}/bin/mariadbd", f"{JNIDIR}/libmysqld.so")

# Copy MariaDB errmsg.sys
for root_dir, _, files in os.walk(f"{TMP}/extracted"):
    if "errmsg.sys" in files:
        shutil.copy(os.path.join(root_dir, "errmsg.sys"), f"{ASSETS_ERRMSG}/errmsg.sys")
        print("Copied errmsg.sys")
        break

def clean_soname(name: str) -> str:
    m = re.match(r"^(lib.+)\.so\.([0-9.]+)$", name)
    if not m:
        return name
    base, ver = m.group(1), m.group(2).replace(".", "_")
    res = f"{base}_{ver}.so"
    assert len(res) == len(name), f"Length mismatch: {name} vs {res}"
    return res

# Copy all shared libraries from usr/lib
lib_dir = f"{usr_dir}/lib"
if os.path.isdir(lib_dir):
    for entry in os.listdir(lib_dir):
        full = os.path.join(lib_dir, entry)
        if os.path.isfile(full) and ".so" in entry:
            cleaned = clean_soname(entry)
            if cleaned.startswith("lib") and cleaned.endswith(".so"):
                shutil.copy2(full, os.path.join(JNIDIR, cleaned))

# Copy any PHP shared extensions (e.g., opcache.so, gd.so)
php_ext_dir = f"{usr_dir}/lib/php"
ext_names = []
if os.path.isdir(php_ext_dir):
    for root_dir, _, files in os.walk(php_ext_dir):
        if "/build" in root_dir:
            continue
        for fn in files:
            if fn.endswith(".so"):
                target_name = fn if fn.startswith("lib") else f"libphpext_{fn}"
                shutil.copy2(os.path.join(root_dir, fn), os.path.join(JNIDIR, target_name))
                ext_names.append(target_name)

with open("app/src/main/assets/php_extensions.txt", "w") as f:
    f.write("\n".join(sorted(set(ext_names))))
print("Packaged PHP extensions:", ext_names)

# Patch ELF DT_NEEDED, DT_SONAME, and DT_VERNEED (.gnu.version_r) in-place
def patch_elf_in_place(filepath: str):
    with open(filepath, "rb") as f:
        data = bytearray(f.read())
    if data[:4] != b"\x7fELF" or data[4] != 2 or data[5] != 1:
        return
    e_shoff = struct.unpack_from("<Q", data, 40)[0]
    e_shentsize, e_shnum, e_shstrndx = struct.unpack_from("<HHH", data, 58)
    if e_shoff == 0 or e_shnum == 0:
        return
    shstr_off = struct.unpack_from("<Q", data, e_shoff + e_shstrndx * e_shentsize + 24)[0]
    sections = {}
    for i in range(e_shnum):
        off = e_shoff + i * e_shentsize
        sh_name, sh_type, _, _, sh_offset, sh_size = struct.unpack_from("<IIQQQQ", data, off)
        end = data.find(b"\x00", shstr_off + sh_name)
        name = data[shstr_off + sh_name:end].decode("utf-8", errors="ignore")
        sections[name] = (sh_type, sh_offset, sh_size)
    if ".dynstr" not in sections or ".dynamic" not in sections:
        return
    _, dynstr_off, dynstr_size = sections[".dynstr"]
    _, dynamic_off, dynamic_size = sections[".dynamic"]
    modified = False

    def patch_str_at(str_idx: int):
        nonlocal modified
        if str_idx <= 0 or str_idx >= dynstr_size:
            return
        start = dynstr_off + str_idx
        end = data.find(b"\x00", start)
        if end == -1:
            return
        orig = data[start:end].decode("utf-8", errors="ignore")
        new_name = clean_soname(orig)
        if new_name != orig:
            data[start:end] = new_name.encode("utf-8")
            modified = True

    for pos in range(dynamic_off, dynamic_off + dynamic_size, 16):
        d_tag, d_val = struct.unpack_from("<QQ", data, pos)
        if d_tag == 0:
            break
        if d_tag in (1, 14):
            patch_str_at(d_val)

    if ".gnu.version_r" in sections:
        _, vn_off, vn_size = sections[".gnu.version_r"]
        cur = vn_off
        while cur < vn_off + vn_size:
            _, _, vn_file, _, vn_next = struct.unpack_from("<HHIII", data, cur)
            patch_str_at(vn_file)
            if vn_next == 0:
                break
            cur += vn_next

    if modified:
        with open(filepath, "wb") as f:
            f.write(data)

so_files = [os.path.join(JNIDIR, fn) for fn in os.listdir(JNIDIR) if fn.endswith(".so")]
for so in so_files:
    patch_elf_in_place(so)

print(f"Successfully prepared and patched {len(so_files)} native libraries in {JNIDIR}.")
