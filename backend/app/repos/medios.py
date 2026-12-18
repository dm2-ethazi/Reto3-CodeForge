"""Almacén de medios por huella SHA-256.

Decisión del contrato (10.1): el binario va al sistema de ficheros con una ruta
derivada de su huella y en la base solo quedan huella, MIME, tamaño, duración y
ruta. Se gana streaming con ``Range``, copias independientes y una base ligera;
la huella garantiza que lo servido es exactamente lo registrado y deduplica.

Aquí vive también la validación en servidor: MIME real, decodificación de la
imagen, reescalado, miniatura y duración real del vídeo con ``ffprobe``.
"""

from __future__ import annotations

import hashlib
import json
import shutil
import subprocess
import tempfile
from io import BytesIO
from pathlib import Path
from threading import RLock
from uuid import uuid4

from PIL import Image, ImageOps, UnidentifiedImageError

from app.core.config import Ajustes
from app.core.errors import ApiError
from app.core.logging import obtener_logger
from app.repos.base import MaterialInfo

LOGGER = obtener_logger("anuario.medios")

MIMES_IMAGEN = {"image/jpeg", "image/png", "image/webp"}
FORMATOS_IMAGEN = {"JPEG", "PNG", "WEBP"}
MIMES_VIDEO = {"video/mp4"}
EXTENSION_IMAGEN = {"JPEG": "jpg", "PNG": "png", "WEBP": "webp"}


class AlmacenMedios:
    """Guarda binarios en ``datos/medios/{aa}/{sha256}.{ext}`` y su índice."""

    def __init__(self, ajustes: Ajustes) -> None:
        """Trabaja sobre ``datos/medios`` con un ``indice.json`` de huellas protegido
        por cerrojo.
        """
        self._dir = ajustes.medios_dir
        self._indice = self._dir / "indice.json"
        self._ajustes = ajustes
        self._lock = RLock()

    # --- Índice ------------------------------------------------------------
    def _leer_indice(self) -> dict[str, dict[str, object]]:
        """Lee el índice de medios; si falta o está corrupto devuelve uno vacío y lo
        avisa en el log.
        """
        if not self._indice.exists():
            return {}
        try:
            return json.loads(self._indice.read_text(encoding="utf-8"))
        except json.JSONDecodeError:
            LOGGER.warning("indice_medios_corrupto", ruta=str(self._indice))
            return {}

    def _escribir_indice(self, indice: dict[str, dict[str, object]]) -> None:
        """Escribe el índice completo en JSON legible."""
        self._dir.mkdir(parents=True, exist_ok=True)
        self._indice.write_text(json.dumps(indice, ensure_ascii=False, indent=2), encoding="utf-8")

    def _registrar(self, material: MaterialInfo) -> MaterialInfo:
        """Añade o sustituye la entrada del medio en el índice, indexada por SHA-256."""
        with self._lock:
            indice = self._leer_indice()
            indice[material.sha256] = {
                "tipo": material.tipo,
                "mime": material.mime,
                "bytes": material.bytes,
                "ruta": material.ruta,
                "duracion_s": material.duracion_s,
                "miniatura": material.miniatura,
                "poster": material.poster,
            }
            self._escribir_indice(indice)
        return material

    def obtener(self, sha256: str) -> MaterialInfo | None:
        """Metadatos del medio por su huella, o ``None`` si no está en el índice."""
        with self._lock:
            datos = self._leer_indice().get(sha256)
        if datos is None:
            return None
        # El índice es JSON: se comprueba el tipo antes de convertirlo.
        tamano = datos.get("bytes", 0)
        duracion = datos.get("duracion_s")
        miniatura = datos.get("miniatura")
        poster = datos.get("poster")
        return MaterialInfo(
            sha256=sha256,
            tipo=str(datos.get("tipo", "")),
            mime=str(datos.get("mime", "application/octet-stream")),
            bytes=int(tamano) if isinstance(tamano, int | str) else 0,
            ruta=str(datos.get("ruta", "")),
            duracion_s=int(duracion) if isinstance(duracion, int | str) else None,
            miniatura=str(miniatura) if miniatura else None,
            poster=str(poster) if poster else None,
        )

    def ruta(self, material: MaterialInfo) -> Path:
        """Ruta absoluta del binario del medio dentro del volumen."""
        return self._dir / material.ruta

    def ruta_miniatura(self, material: MaterialInfo) -> Path | None:
        """Ruta de la miniatura (imagen) o del póster (vídeo) si existe en disco."""
        for candidato in (material.miniatura, material.poster):
            if candidato:
                ruta = self._dir / candidato
                if ruta.exists():
                    return ruta
        return None

    # --- Imágenes ----------------------------------------------------------
    def guardar_imagen(self, contenido: bytes, tipo: str) -> MaterialInfo:
        """Valida, reescala a 1080 px y guarda la imagen y su miniatura de 320 px."""
        if len(contenido) > self._ajustes.imagen_max_bytes:
            raise ApiError(
                "MEDIO_DEMASIADO_GRANDE",
                f"La imagen supera el límite de {self._ajustes.imagen_max_bytes // (1024 * 1024)} MB.",
                413,
            )
        try:
            with Image.open(BytesIO(contenido)) as comprobacion:
                formato = comprobacion.format
                comprobacion.verify()
        except (UnidentifiedImageError, OSError) as exc:
            raise ApiError("MEDIO_NO_VALIDO", "La imagen está corrupta o no es válida.", 415) from exc

        if formato not in FORMATOS_IMAGEN:
            raise ApiError("MEDIO_NO_VALIDO", f"Formato de imagen no admitido: {formato}.", 415)

        try:
            with Image.open(BytesIO(contenido)) as original:
                imagen = ImageOps.exif_transpose(original)
                if imagen.mode not in ("RGB", "L"):
                    imagen = imagen.convert("RGB")
                principal = imagen.copy()
                principal.thumbnail((self._ajustes.imagen_lado_max, self._ajustes.imagen_lado_max))
                buffer = BytesIO()
                principal.save(buffer, format="JPEG", quality=85, optimize=True)
                bytes_principal = buffer.getvalue()

                miniatura = imagen.copy()
                miniatura.thumbnail((self._ajustes.miniatura_lado, self._ajustes.miniatura_lado))
                buffer_mini = BytesIO()
                miniatura.save(buffer_mini, format="JPEG", quality=80, optimize=True)
                bytes_miniatura = buffer_mini.getvalue()
        except OSError as exc:
            raise ApiError("MEDIO_NO_VALIDO", "No se pudo procesar la imagen.", 415) from exc

        sha = hashlib.sha256(bytes_principal).hexdigest()
        relativa = f"{sha[:2]}/{sha}.jpg"
        relativa_mini = f"{sha[:2]}/{sha}.miniatura.jpg"
        destino = self._dir / relativa
        destino.parent.mkdir(parents=True, exist_ok=True)
        if not destino.exists():
            destino.write_bytes(bytes_principal)
        ruta_mini = self._dir / relativa_mini
        if not ruta_mini.exists():
            ruta_mini.write_bytes(bytes_miniatura)

        material = MaterialInfo(
            sha256=sha,
            tipo=tipo,
            mime="image/jpeg",
            bytes=len(bytes_principal),
            ruta=relativa,
            miniatura=relativa_mini,
        )
        LOGGER.info("medio_guardado", tipo=tipo, sha256=sha, bytes=material.bytes)
        return self._registrar(material)

    # --- Vídeo -------------------------------------------------------------
    def guardar_video(self, contenido: bytes) -> MaterialInfo:
        """Valida el MIME, mide la duración real con ffprobe y genera el póster."""
        if len(contenido) > self._ajustes.video_max_bytes:
            raise ApiError(
                "MEDIO_DEMASIADO_GRANDE",
                f"El vídeo supera el límite de {self._ajustes.video_max_bytes // (1024 * 1024)} MB.",
                413,
            )
        self._dir.mkdir(parents=True, exist_ok=True)
        with tempfile.NamedTemporaryFile(dir=self._dir, suffix=".mp4", delete=False) as temporal:
            temporal.write(contenido)
            ruta_temporal = Path(temporal.name)

        try:
            duracion = self._duracion(ruta_temporal)
            if duracion > self._ajustes.video_max_segundos:
                raise ApiError(
                    "VIDEO_DEMASIADO_LARGO",
                    (
                        f"El vídeo dura {duracion:.0f} s y el máximo es "
                        f"{self._ajustes.video_max_segundos} s."
                    ),
                    422,
                )
            sha = hashlib.sha256(contenido).hexdigest()
            relativa = f"{sha[:2]}/{sha}.mp4"
            destino = self._dir / relativa
            destino.parent.mkdir(parents=True, exist_ok=True)
            if not destino.exists():
                shutil.move(str(ruta_temporal), destino)
            póster = self._poster(destino, sha)
        finally:
            ruta_temporal.unlink(missing_ok=True)

        material = MaterialInfo(
            sha256=sha,
            tipo="VIDEO",
            mime="video/mp4",
            bytes=len(contenido),
            ruta=relativa,
            duracion_s=max(1, min(int(round(duracion)), self._ajustes.video_max_segundos)),
            poster=póster,
        )
        LOGGER.info("medio_guardado", tipo="VIDEO", sha256=sha, bytes=material.bytes, duracion_s=duracion)
        return self._registrar(material)

    def _duracion(self, ruta: Path) -> float:
        """Duración real del vídeo en segundos medida con ``ffprobe``; si no se puede
        medir, lo rechaza.
        """
        try:
            salida = subprocess.run(  # noqa: S603 - ruta propia, sin entrada del usuario
                [
                    "ffprobe",
                    "-v",
                    "error",
                    "-show_entries",
                    "format=duration",
                    "-of",
                    "json",
                    str(ruta),
                ],
                capture_output=True,
                text=True,
                timeout=30,
                check=False,
            )
        except FileNotFoundError as exc:
            raise ApiError(
                "VALIDADOR_NO_DISPONIBLE",
                "El servidor no tiene ffprobe: no se puede validar el vídeo.",
                503,
            ) from exc
        if salida.returncode != 0:
            raise ApiError("MEDIO_NO_VALIDO", "El vídeo está corrupto o no es válido.", 415)
        try:
            datos = json.loads(salida.stdout)
            return float(datos["format"]["duration"])
        except (KeyError, TypeError, ValueError) as exc:
            raise ApiError("MEDIO_NO_VALIDO", "No se pudo leer la duración del vídeo.", 415) from exc

    def _poster(self, video: Path, sha: str) -> str | None:
        """Extrae el primer fotograma del vídeo con ``ffmpeg`` como póster JPEG;
        ``None`` si falla.
        """
        relativa = f"{sha[:2]}/{sha}.poster.jpg"
        destino = self._dir / relativa
        if destino.exists():
            return relativa
        try:
            resultado = subprocess.run(  # noqa: S603 - ruta propia, sin entrada del usuario
                [
                    "ffmpeg",
                    "-y",
                    "-ss",
                    "0",
                    "-i",
                    str(video),
                    "-frames:v",
                    "1",
                    "-vf",
                    "scale=640:-1",
                    str(destino),
                ],
                capture_output=True,
                timeout=60,
                check=False,
            )
        except (FileNotFoundError, subprocess.TimeoutExpired):
            LOGGER.warning("poster_no_generado", sha256=sha)
            return None
        if resultado.returncode != 0 or not destino.exists():
            LOGGER.warning("poster_no_generado", sha256=sha, codigo=resultado.returncode)
            return None
        return relativa

    # --- Limpieza ----------------------------------------------------------
    def eliminar(self, sha256: str) -> None:
        """Borra el binario y sus derivados; la deduplicación la decide el servicio."""
        material = self.obtener(sha256)
        if material is None:
            return
        for relativa in (material.ruta, material.miniatura, material.poster):
            if relativa:
                (self._dir / relativa).unlink(missing_ok=True)
        with self._lock:
            indice = self._leer_indice()
            indice.pop(sha256, None)
            self._escribir_indice(indice)
        LOGGER.info("medio_eliminado", sha256=sha256)


def nombre_temporal() -> str:
    """Nombre único auxiliar para trabajos de importación."""
    return uuid4().hex
