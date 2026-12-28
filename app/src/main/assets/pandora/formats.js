/* Pandora — catálogo de formatos. Reconhecimento por extensão não garante decodificação. */
const PandoraFormats=(()=>{
 const categories=[
 {
  "label": "Imagens",
  "type": "image",
  "viewer": "image",
  "formats": [
   {
    "ext": "jpg",
    "description": "JPEG"
   },
   {
    "ext": "jpeg",
    "description": "JPEG"
   },
   {
    "ext": "jpe",
    "description": "JPEG"
   },
   {
    "ext": "png",
    "description": "PNG"
   },
   {
    "ext": "apng",
    "description": "PNG animado"
   },
   {
    "ext": "webp",
    "description": "WebP"
   },
   {
    "ext": "avif",
    "description": "AVIF"
   },
   {
    "ext": "gif",
    "description": "GIF"
   },
   {
    "ext": "bmp",
    "description": "Bitmap"
   },
   {
    "ext": "dib",
    "description": "Device Independent Bitmap"
   },
   {
    "ext": "heic",
    "description": "HEIC"
   },
   {
    "ext": "heif",
    "description": "HEIF"
   },
   {
    "ext": "tif",
    "description": "TIFF"
   },
   {
    "ext": "tiff",
    "description": "TIFF"
   },
   {
    "ext": "tga",
    "description": "Targa"
   },
   {
    "ext": "ico",
    "description": "Ícone"
   },
   {
    "ext": "icns",
    "description": "Ícone Apple"
   },
   {
    "ext": "dds",
    "description": "DirectDraw Surface"
   },
   {
    "ext": "psd",
    "description": "Photoshop"
   },
   {
    "ext": "psb",
    "description": "Photoshop Large Document"
   },
   {
    "ext": "rpgmvp",
    "description": "RPG Maker MV — imagem PNG encapsulada"
   },
   {
    "ext": "png_",
    "description": "RPG Maker MZ — imagem PNG encapsulada"
   },
   {
    "ext": "ipv",
    "description": "ibisPaint — prévia PNG incorporada quando disponível"
   },
   {
    "ext": "xcf",
    "description": "GIMP"
   },
   {
    "ext": "exr",
    "description": "OpenEXR"
   },
   {
    "ext": "hdr",
    "description": "Radiance HDR"
   },
   {
    "ext": "jxl",
    "description": "JPEG XL"
   }
  ]
 },
 {
  "label": "Imagens vetoriais",
  "type": "image",
  "viewer": "vector",
  "formats": [
   {
    "ext": "svg",
    "description": "SVG"
   },
   {
    "ext": "svgz",
    "description": "SVG compactado"
   },
   {
    "ext": "ai",
    "description": "Adobe Illustrator"
   },
   {
    "ext": "eps",
    "description": "Encapsulated PostScript"
   },
   {
    "ext": "ps",
    "description": "PostScript"
   },
   {
    "ext": "cdr",
    "description": "CorelDRAW"
   },
   {
    "ext": "emf",
    "description": "Enhanced Metafile"
   },
   {
    "ext": "wmf",
    "description": "Windows Metafile"
   }
  ]
 },
 {
  "label": "Fotografias RAW",
  "type": "image",
  "viewer": "raw",
  "formats": [
   {
    "ext": "raw",
    "description": "RAW genérico"
   },
   {
    "ext": "dng",
    "description": "Digital Negative"
   },
   {
    "ext": "cr2",
    "description": "Canon RAW"
   },
   {
    "ext": "cr3",
    "description": "Canon RAW"
   },
   {
    "ext": "nef",
    "description": "Nikon RAW"
   },
   {
    "ext": "nrw",
    "description": "Nikon RAW"
   },
   {
    "ext": "arw",
    "description": "Sony RAW"
   },
   {
    "ext": "srf",
    "description": "Sony RAW"
   },
   {
    "ext": "sr2",
    "description": "Sony RAW"
   },
   {
    "ext": "raf",
    "description": "Fujifilm RAW"
   },
   {
    "ext": "orf",
    "description": "Olympus RAW"
   },
   {
    "ext": "rw2",
    "description": "Panasonic RAW"
   },
   {
    "ext": "pef",
    "description": "Pentax RAW"
   },
   {
    "ext": "srw",
    "description": "Samsung RAW"
   }
  ]
 },
 {
  "label": "Áudios e músicas",
  "type": "audio",
  "viewer": "audio",
  "formats": [
   {
    "ext": "mp3",
    "description": "MP3"
   },
   {
    "ext": "m4a",
    "description": "MPEG-4 Audio"
   },
   {
    "ext": "aac",
    "description": "AAC"
   },
   {
    "ext": "wav",
    "description": "Waveform Audio"
   },
   {
    "ext": "wave",
    "description": "Waveform Audio"
   },
   {
    "ext": "flac",
    "description": "FLAC"
   },
   {
    "ext": "ogg",
    "description": "Ogg"
   },
   {
    "ext": "oga",
    "description": "Ogg Audio"
   },
   {
    "ext": "opus",
    "description": "Opus"
   },
   {
    "ext": "wma",
    "description": "Windows Media Audio"
   },
   {
    "ext": "aif",
    "description": "AIFF"
   },
   {
    "ext": "aiff",
    "description": "AIFF"
   },
   {
    "ext": "alac",
    "description": "Apple Lossless"
   },
   {
    "ext": "ape",
    "description": "Monkey's Audio"
   },
   {
    "ext": "amr",
    "description": "Adaptive Multi-Rate"
   },
   {
    "ext": "mid",
    "description": "MIDI"
   },
   {
    "ext": "midi",
    "description": "MIDI"
   },
   {
    "ext": "mod",
    "description": "Módulo musical"
   },
   {
    "ext": "xm",
    "description": "FastTracker"
   },
   {
    "ext": "it",
    "description": "Impulse Tracker"
   },
   {
    "ext": "s3m",
    "description": "Scream Tracker"
   },
   {
    "ext": "ac3",
    "description": "Dolby Digital"
   },
   {
    "ext": "dts",
    "description": "DTS"
   }
  ]
 },
 {
  "label": "Vídeos",
  "type": "video",
  "viewer": "video",
  "formats": [
   {
    "ext": "mp4",
    "description": "MPEG-4"
   },
   {
    "ext": "m4v",
    "description": "MPEG-4 Video"
   },
   {
    "ext": "mkv",
    "description": "Matroska"
   },
   {
    "ext": "mov",
    "description": "QuickTime"
   },
   {
    "ext": "avi",
    "description": "AVI"
   },
   {
    "ext": "webm",
    "description": "WebM"
   },
   {
    "ext": "wmv",
    "description": "Windows Media Video"
   },
   {
    "ext": "flv",
    "description": "Flash Video"
   },
   {
    "ext": "f4v",
    "description": "Flash Video"
   },
   {
    "ext": "mpeg",
    "description": "MPEG"
   },
   {
    "ext": "mpg",
    "description": "MPEG"
   },
   {
    "ext": "3gp",
    "description": "3GPP"
   },
   {
    "ext": "3g2",
    "description": "3GPP2"
   },
   {
    "ext": "ts",
    "description": "MPEG Transport Stream"
   },
   {
    "ext": "mts",
    "description": "AVCHD"
   },
   {
    "ext": "m2ts",
    "description": "Blu-ray Transport Stream"
   },
   {
    "ext": "vob",
    "description": "DVD Video"
   },
   {
    "ext": "ogv",
    "description": "Ogg Video"
   },
   {
    "ext": "asf",
    "description": "Advanced Systems Format"
   },
   {
    "ext": "rm",
    "description": "RealMedia"
   },
   {
    "ext": "rmvb",
    "description": "RealMedia Variable Bitrate"
   }
  ]
 },
 {
  "label": "Legendas e letras musicais",
  "type": "doc",
  "viewer": "text",
  "formats": [
   {
    "ext": "srt",
    "description": "SubRip"
   },
   {
    "ext": "ass",
    "description": "Advanced SubStation Alpha"
   },
   {
    "ext": "ssa",
    "description": "SubStation Alpha"
   },
   {
    "ext": "sub",
    "description": "Legendas"
   },
   {
    "ext": "vtt",
    "description": "WebVTT"
   },
   {
    "ext": "smi",
    "description": "SAMI"
   },
   {
    "ext": "lrc",
    "description": "Letras sincronizadas"
   },
   {
    "ext": "sbv",
    "description": "SubViewer"
   }
  ]
 },
 {
  "label": "Documentos e textos",
  "type": "doc",
  "viewer": "document",
  "formats": [
   {
    "ext": "pdf",
    "description": "PDF"
   },
   {
    "ext": "txt",
    "description": "Texto simples"
   },
   {
    "ext": "doc",
    "description": "Word"
   },
   {
    "ext": "docx",
    "description": "Word"
   },
   {
    "ext": "docm",
    "description": "Word com macros"
   },
   {
    "ext": "dot",
    "description": "Modelo Word"
   },
   {
    "ext": "dotx",
    "description": "Modelo Word"
   },
   {
    "ext": "odt",
    "description": "OpenDocument Text"
   },
   {
    "ext": "rtf",
    "description": "Rich Text Format"
   },
   {
    "ext": "md",
    "description": "Markdown"
   },
   {
    "ext": "markdown",
    "description": "Markdown"
   },
   {
    "ext": "tex",
    "description": "LaTeX"
   },
   {
    "ext": "pages",
    "description": "Apple Pages"
   },
   {
    "ext": "log",
    "description": "Registro de texto"
   },
   {
    "ext": "nfo",
    "description": "Informações em texto"
   }
  ]
 },
 {
  "label": "Planilhas",
  "type": "doc",
  "viewer": "spreadsheet",
  "formats": [
   {
    "ext": "xls",
    "description": "Excel"
   },
   {
    "ext": "xlsx",
    "description": "Excel"
   },
   {
    "ext": "xlsm",
    "description": "Excel com macros"
   },
   {
    "ext": "xlsb",
    "description": "Excel Binary"
   },
   {
    "ext": "csv",
    "description": "Comma-Separated Values"
   },
   {
    "ext": "tsv",
    "description": "Tab-Separated Values"
   },
   {
    "ext": "ods",
    "description": "OpenDocument Spreadsheet"
   },
   {
    "ext": "ots",
    "description": "Modelo OpenDocument"
   },
   {
    "ext": "numbers",
    "description": "Apple Numbers"
   }
  ]
 },
 {
  "label": "Apresentações",
  "type": "doc",
  "viewer": "presentation",
  "formats": [
   {
    "ext": "ppt",
    "description": "PowerPoint"
   },
   {
    "ext": "pptx",
    "description": "PowerPoint"
   },
   {
    "ext": "pptm",
    "description": "PowerPoint com macros"
   },
   {
    "ext": "pps",
    "description": "Apresentação PowerPoint"
   },
   {
    "ext": "ppsx",
    "description": "Apresentação PowerPoint"
   },
   {
    "ext": "pot",
    "description": "Modelo PowerPoint"
   },
   {
    "ext": "potx",
    "description": "Modelo PowerPoint"
   },
   {
    "ext": "odp",
    "description": "OpenDocument Presentation"
   },
   {
    "ext": "otp",
    "description": "Modelo OpenDocument"
   },
   {
    "ext": "key",
    "description": "Apple Keynote"
   }
  ]
 },
 {
  "label": "Livros digitais",
  "type": "doc",
  "viewer": "ebook",
  "formats": [
   {
    "ext": "epub",
    "description": "EPUB"
   },
   {
    "ext": "mobi",
    "description": "Mobipocket"
   },
   {
    "ext": "azw",
    "description": "Kindle"
   },
   {
    "ext": "azw3",
    "description": "Kindle"
   },
   {
    "ext": "kfx",
    "description": "Kindle"
   },
   {
    "ext": "fb2",
    "description": "FictionBook"
   },
   {
    "ext": "fb2.zip",
    "description": "FictionBook compactado"
   },
   {
    "ext": "djvu",
    "description": "DjVu"
   },
   {
    "ext": "djv",
    "description": "DjVu"
   },
   {
    "ext": "lit",
    "description": "Microsoft Reader"
   },
   {
    "ext": "pdb",
    "description": "Palm Database / eBooks"
   }
  ]
 },
 {
  "label": "Histórias em quadrinhos e mangás",
  "type": "doc",
  "viewer": "comic",
  "formats": [
   {
    "ext": "cbr",
    "description": "Comic Book RAR"
   },
   {
    "ext": "cbz",
    "description": "Comic Book ZIP"
   },
   {
    "ext": "cb7",
    "description": "Comic Book 7-Zip"
   },
   {
    "ext": "cbt",
    "description": "Comic Book TAR"
   },
   {
    "ext": "cba",
    "description": "Comic Book ACE"
   },
   {
    "ext": "pdf",
    "description": "Quadrinhos em PDF"
   },
   {
    "ext": "epub",
    "description": "Quadrinhos em EPUB"
   }
  ]
 },
 {
  "label": "Arquivos compactados",
  "type": "archive",
  "viewer": "archive",
  "formats": [
   {
    "ext": "zip",
    "description": "ZIP"
   },
   {
    "ext": "rar",
    "description": "RAR"
   },
   {
    "ext": "7z",
    "description": "7-Zip"
   },
   {
    "ext": "tar",
    "description": "TAR"
   },
   {
    "ext": "gz",
    "description": "Gzip"
   },
   {
    "ext": "tgz",
    "description": "TAR + Gzip"
   },
   {
    "ext": "tar.gz",
    "description": "TAR + Gzip"
   },
   {
    "ext": "bz2",
    "description": "Bzip2"
   },
   {
    "ext": "tbz2",
    "description": "TAR + Bzip2"
   },
   {
    "ext": "tar.bz2",
    "description": "TAR + Bzip2"
   },
   {
    "ext": "xz",
    "description": "XZ"
   },
   {
    "ext": "txz",
    "description": "TAR + XZ"
   },
   {
    "ext": "tar.xz",
    "description": "TAR + XZ"
   },
   {
    "ext": "zst",
    "description": "Zstandard"
   },
   {
    "ext": "zstd",
    "description": "Zstandard"
   },
   {
    "ext": "lz",
    "description": "Lzip"
   },
   {
    "ext": "lzma",
    "description": "LZMA"
   },
   {
    "ext": "lzh",
    "description": "LHA"
   },
   {
    "ext": "lha",
    "description": "LHA"
   },
   {
    "ext": "cab",
    "description": "Microsoft Cabinet"
   },
   {
    "ext": "arj",
    "description": "ARJ"
   },
   {
    "ext": "jar",
    "description": "Java Archive"
   },
   {
    "ext": "war",
    "description": "Web Application Archive"
   },
   {
    "ext": "rpa",
    "description": "Ren'Py Archive"
   },
   {
    "ext": "iso",
    "description": "Imagem ISO 9660 / Joliet / Rock Ridge"
   },
   {
    "ext": "cso",
    "description": "Imagem PSP comprimida CISO v1"
   },
   {
    "ext": "pbp",
    "description": "Pacote PSP EBOOT (seções)"
   },
   {
    "ext": "tar.lzma",
    "description": "TAR + LZMA"
   },
   {
    "ext": "tlz",
    "description": "TAR + LZMA"
   }
  ]
 },
 {
  "label": "Aplicativos Android",
  "type": "app",
  "viewer": "package",
  "formats": [
   {
    "ext": "apk",
    "description": "Android Package"
   },
   {
    "ext": "apks",
    "description": "APK Set"
   },
   {
    "ext": "xapk",
    "description": "XAPK"
   },
   {
    "ext": "apkm",
    "description": "APKM"
   },
   {
    "ext": "aab",
    "description": "Android App Bundle"
   },
   {
    "ext": "obb",
    "description": "Opaque Binary Blob"
   },
   {
    "ext": "dex",
    "description": "Dalvik Executable"
   }
  ]
 },
 {
  "label": "Arquivos de jogos e engines",
  "type": "file",
  "viewer": "game",
  "formats": [
   {
    "ext": "rpgmvp",
    "description": "RPG Maker MV, imagem criptografada"
   },
   {
    "ext": "rpgmvo",
    "description": "RPG Maker MV, áudio criptografado"
   },
   {
    "ext": "rpgmvm",
    "description": "RPG Maker MV, áudio criptografado"
   },
   {
    "ext": "rpa",
    "description": "Ren'Py Archive"
   },
   {
    "ext": "rpy",
    "description": "Ren'Py Script"
   },
   {
    "ext": "rpyc",
    "description": "Ren'Py Script compilado"
   },
   {
    "ext": "pck",
    "description": "Pacote Godot ou outro formato"
   },
   {
    "ext": "pak",
    "description": "Pacote de recursos"
   },
   {
    "ext": "wad",
    "description": "Pacote de recursos"
   },
   {
    "ext": "vpk",
    "description": "Valve Pack"
   },
   {
    "ext": "assets",
    "description": "Unity Assets"
   },
   {
    "ext": "bundle",
    "description": "Pacote de recursos"
   },
   {
    "ext": "unity3d",
    "description": "Unity Asset Bundle"
   },
   {
    "ext": "uasset",
    "description": "Unreal Engine Asset"
   },
   {
    "ext": "umap",
    "description": "Unreal Engine Map"
   },
   {
    "ext": "sav",
    "description": "Dados salvos"
   },
   {
    "ext": "save",
    "description": "Dados salvos"
   },
   {
    "ext": "prx",
    "description": "Módulo PSP"
   },
   {
    "ext": "pmf",
    "description": "Vídeo PSP (PSMF)"
   },
   {
    "ext": "at3",
    "description": "Áudio ATRAC"
   },
   {
    "ext": "sfo",
    "description": "Metadados PlayStation"
   }
  ]
 },
 {
  "label": "Programação e desenvolvimento",
  "type": "doc",
  "viewer": "text",
  "formats": [
   {
    "ext": "html",
    "description": "HTML"
   },
   {
    "ext": "htm",
    "description": "HTML"
   },
   {
    "ext": "css",
    "description": "CSS"
   },
   {
    "ext": "scss",
    "description": "Sass"
   },
   {
    "ext": "js",
    "description": "JavaScript"
   },
   {
    "ext": "jsx",
    "description": "JavaScript JSX"
   },
   {
    "ext": "ts",
    "description": "TypeScript"
   },
   {
    "ext": "tsx",
    "description": "TypeScript JSX"
   },
   {
    "ext": "json",
    "description": "JSON"
   },
   {
    "ext": "xml",
    "description": "XML"
   },
   {
    "ext": "yaml",
    "description": "YAML"
   },
   {
    "ext": "yml",
    "description": "YAML"
   },
   {
    "ext": "toml",
    "description": "TOML"
   },
   {
    "ext": "ini",
    "description": "Configuração"
   },
   {
    "ext": "cfg",
    "description": "Configuração"
   },
   {
    "ext": "conf",
    "description": "Configuração"
   },
   {
    "ext": "py",
    "description": "Python"
   },
   {
    "ext": "java",
    "description": "Java"
   },
   {
    "ext": "kt",
    "description": "Kotlin"
   },
   {
    "ext": "kts",
    "description": "Kotlin Script"
   },
   {
    "ext": "c",
    "description": "C"
   },
   {
    "ext": "h",
    "description": "C Header"
   },
   {
    "ext": "cpp",
    "description": "C++"
   },
   {
    "ext": "hpp",
    "description": "C++ Header"
   },
   {
    "ext": "cs",
    "description": "C#"
   },
   {
    "ext": "go",
    "description": "Go"
   },
   {
    "ext": "rs",
    "description": "Rust"
   },
   {
    "ext": "php",
    "description": "PHP"
   },
   {
    "ext": "rb",
    "description": "Ruby"
   },
   {
    "ext": "lua",
    "description": "Lua"
   },
   {
    "ext": "sh",
    "description": "Shell Script"
   },
   {
    "ext": "bat",
    "description": "Windows Batch"
   },
   {
    "ext": "ps1",
    "description": "PowerShell"
   },
   {
    "ext": "sql",
    "description": "SQL"
   },
   {
    "ext": "gradle",
    "description": "Gradle"
   },
   {
    "ext": "properties",
    "description": "Configurações Java"
   }
  ]
 },
 {
  "label": "Modelos e objetos 3D",
  "type": "file",
  "viewer": "model",
  "formats": [
   {
    "ext": "obj",
    "description": "Wavefront OBJ"
   },
   {
    "ext": "fbx",
    "description": "Autodesk FBX"
   },
   {
    "ext": "glb",
    "description": "Binary glTF"
   },
   {
    "ext": "gltf",
    "description": "glTF"
   },
   {
    "ext": "stl",
    "description": "Stereolithography"
   },
   {
    "ext": "dae",
    "description": "COLLADA"
   },
   {
    "ext": "3ds",
    "description": "3D Studio"
   },
   {
    "ext": "blend",
    "description": "Blender"
   },
   {
    "ext": "ply",
    "description": "Polygon File Format"
   },
   {
    "ext": "3mf",
    "description": "3D Manufacturing Format"
   },
   {
    "ext": "usd",
    "description": "Universal Scene Description"
   },
   {
    "ext": "usdz",
    "description": "USDZ"
   },
   {
    "ext": "skp",
    "description": "SketchUp"
   }
  ]
 },
 {
  "label": "Fontes tipográficas",
  "type": "file",
  "viewer": "font",
  "formats": [
   {
    "ext": "ttf",
    "description": "TrueType"
   },
   {
    "ext": "otf",
    "description": "OpenType"
   },
   {
    "ext": "ttc",
    "description": "TrueType Collection"
   },
   {
    "ext": "woff",
    "description": "Web Open Font Format"
   },
   {
    "ext": "woff2",
    "description": "Web Open Font Format 2"
   },
   {
    "ext": "eot",
    "description": "Embedded OpenType"
   },
   {
    "ext": "pfb",
    "description": "PostScript Type 1"
   }
  ]
 },
 {
  "label": "Bancos de dados",
  "type": "file",
  "viewer": "database",
  "formats": [
   {
    "ext": "db",
    "description": "Banco de dados genérico"
   },
   {
    "ext": "sqlite",
    "description": "SQLite"
   },
   {
    "ext": "sqlite3",
    "description": "SQLite"
   },
   {
    "ext": "db3",
    "description": "SQLite"
   },
   {
    "ext": "mdb",
    "description": "Microsoft Access"
   },
   {
    "ext": "accdb",
    "description": "Microsoft Access"
   },
   {
    "ext": "dbf",
    "description": "dBase"
   },
   {
    "ext": "sql",
    "description": "Script SQL"
   }
  ]
 },
 {
  "label": "Imagens de discos",
  "type": "file",
  "viewer": "disk",
  "formats": [
   {
    "ext": "iso",
    "description": "Imagem ISO"
   },
   {
    "ext": "img",
    "description": "Imagem de disco"
   },
   {
    "ext": "bin",
    "description": "Imagem binária"
   },
   {
    "ext": "cue",
    "description": "Descritor de disco"
   },
   {
    "ext": "nrg",
    "description": "Nero Disc Image"
   },
   {
    "ext": "mdf",
    "description": "Media Descriptor File"
   },
   {
    "ext": "mds",
    "description": "Media Descriptor Sidecar"
   },
   {
    "ext": "vhd",
    "description": "Disco virtual"
   },
   {
    "ext": "vhdx",
    "description": "Disco virtual"
   },
   {
    "ext": "vmdk",
    "description": "VMware Virtual Disk"
   }
  ]
 },
 {
  "label": "Arquivos binários e diversos",
  "type": "file",
  "viewer": "hex",
  "formats": [
   {
    "ext": "dat",
    "description": "Dados binários"
   },
   {
    "ext": "bin",
    "description": "Binário genérico"
   },
   {
    "ext": "exe",
    "description": "Executável Windows"
   },
   {
    "ext": "dll",
    "description": "Biblioteca Windows"
   },
   {
    "ext": "so",
    "description": "Biblioteca compartilhada"
   },
   {
    "ext": "elf",
    "description": "Executável ELF"
   },
   {
    "ext": "class",
    "description": "Java Bytecode"
   },
   {
    "ext": "cache",
    "description": "Arquivo de cache"
   },
   {
    "ext": "tmp",
    "description": "Arquivo temporário"
   },
   {
    "ext": "bak",
    "description": "Cópia de segurança"
   },
   {
    "ext": "nomedia",
    "description": "Controle de indexação Android"
   }
  ]
 }
];
 const index=new Map();
 for(const category of categories)for(const f of category.formats){
  if(!index.has(f.ext))index.set(f.ext,[]);
  index.get(f.ext).push({ext:f.ext,description:f.description,category:category.label,type:category.type,viewer:category.viewer});
 }
 const compounds=[...index.keys()].filter(x=>x.includes('.')).sort((a,b)=>b.length-a.length);
 function extension(name){
  const n=String(name).toLowerCase();
  if(n==='.nomedia')return 'nomedia';
  const compound=compounds.find(x=>n.length>x.length+1&&n.endsWith('.'+x));if(compound)return compound;
  const i=n.lastIndexOf('.');return i>0&&i<n.length-1?n.slice(i+1):''
 }
 const directText=new Set('txt md markdown tex log nfo rpy csv tsv cue'.split(' '));
 const installable=new Set(['apk','apks','xapk','apkm']);
 function identify(name,hint=''){
  const ext=extension(name),matches=index.get(ext)||[];
  let primary=matches[0];
  if(ext==='ts'&&hint==='doc')primary=matches.find(x=>x.viewer==='text')||primary;
  if(ext==='bin')primary=matches.find(x=>x.viewer==='hex')||primary;
  const type=hint==='folder'?'folder':(primary == null ? void 0 : primary.type)||'file';
  const viewer=(primary == null ? void 0 : primary.viewer)==='text'||directText.has(ext)?'text':(primary == null ? void 0 : primary.viewer)||'hex';
  return {ext,type,description:(primary == null ? void 0 : primary.description)||(ext?'Arquivo '+ext.toUpperCase():'Arquivo sem extensão'),categories:matches.map(x=>x.category),viewer,installable:installable.has(ext),recognized:!!primary}
 }
 return {categories,identify,extension,count:index.size};
})();