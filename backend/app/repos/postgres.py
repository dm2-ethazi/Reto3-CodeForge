"""Repositorio PostgreSQL: modelo objeto-relacional del anuario.

Aquí se usan de verdad los mecanismos del SGBD y no del lenguaje:

* ``tipo_varita`` y ``tipo_ubicacion`` son tipos compuestos: se escriben con
  ``ROW(...)::tipo_*`` y se leen con ``(columna).campo``.
* ``alias`` es un ``TEXT[]`` consultado con ``= ANY`` sobre un índice GIN.
* ``casa`` es un DOMAIN con lista cerrada: el SGBD rechaza una casa inventada.
* ``personal_hogwarts`` hereda de ``personaje``, así que las consultas del
  catálogo devuelven también al personal del castillo.

El módulo se excluye del umbral de cobertura porque necesita el SGBD arrancado;
sus conversiones puras (``fila_a_personaje``) sí se prueban con filas simuladas.
"""

from __future__ import annotations

from datetime import datetime
from typing import Any
from uuid import UUID

import psycopg
from psycopg.rows import dict_row
from psycopg.types.json import Jsonb

from app.core.config import Ajustes
from app.core.errors import ApiError
from app.core.texto import slugify
from app.modelos.dominio import (
    Casa,
    EstadoImportacion,
    EstadoRevision,
    FiltroPersonajes,
    Importacion,
    Medios,
    MotivoRevision,
    Pendiente,
    Personaje,
    UbicacionMuggle,
    Usuario,
    Varita,
)
from app.repos.base import MaterialInfo

# Columnas que devuelve cualquier SELECT del catálogo. Se expanden los tipos
# compuestos para que la fila sea plana y fácil de convertir.
COLUMNAS = """
    id, slug, nombre, casa, rol, anio_nacimiento, origen_id, alias,
    (varita).madera AS varita_madera,
    (varita).nucleo AS varita_nucleo,
    (varita).longitud_cm AS varita_longitud,
    (ubicacion_muggle).latitud AS ubic_latitud,
    (ubicacion_muggle).longitud AS ubic_longitud,
    (ubicacion_muggle).nombre_lugar AS ubic_nombre,
    retrato_sha, video_sha, autorretrato_sha,
    especie, genero, linaje, patronus, animagus,
    fecha_nacimiento, lugar_nacimiento, pais_nacimiento,
    datos_origen, campos_editados, origen_actualizado_en,
    creado_en, actualizado_en
"""

# Campos que la reimportación puede pisar; si están editados, se conservan.
CAMPOS_EDITABLES = (
    "nombre",
    "casa",
    "rol",
    "anio_nacimiento",
    "fecha_nacimiento",
    "lugar_nacimiento",
    "pais_nacimiento",
    "alias",
    "varita",
    "especie",
    "genero",
    "linaje",
    "patronus",
    "animagus",
    "ubicacion_muggle",
)

ORDENES = {
    "nombre": "lower(nombre) ASC",
    "-nombre": "lower(nombre) DESC",
    "casa": "casa ASC, lower(nombre) ASC",
    "-casa": "casa DESC, lower(nombre) ASC",
    "actualizado": "actualizado_en ASC",
    "-actualizado": "actualizado_en DESC",
    "reciente": "actualizado_en DESC",
}

COLUMNA_MEDIO = {
    "RETRATO": "retrato_sha",
    "AUTORRETRATO": "autorretrato_sha",
    "VIDEO": "video_sha",
}


def fila_a_personaje(fila: dict[str, Any]) -> Personaje:
    """Convierte una fila plana de PostgreSQL en el modelo canónico."""
    varita = None
    if any(fila.get(clave) is not None for clave in ("varita_madera", "varita_nucleo", "varita_longitud")):
        varita = Varita(
            madera=fila.get("varita_madera"),
            nucleo=fila.get("varita_nucleo"),
            longitud_cm=float(fila["varita_longitud"]) if fila.get("varita_longitud") is not None else None,
        )
    ubicacion = None
    if fila.get("ubic_latitud") is not None and fila.get("ubic_longitud") is not None:
        ubicacion = UbicacionMuggle(
            latitud=float(fila["ubic_latitud"]),
            longitud=float(fila["ubic_longitud"]),
            nombre_lugar=fila.get("ubic_nombre") or "Sin nombre",
        )
    return Personaje(
        id=fila["id"],
        slug=fila["slug"],
        nombre=fila["nombre"],
        casa=Casa(fila["casa"]),
        rol=fila.get("rol"),
        anio_nacimiento=fila.get("anio_nacimiento"),
        origen_id=fila.get("origen_id"),
        alias=list(fila.get("alias") or []),
        varita=varita,
        ubicacion_muggle=ubicacion,
        especie=fila.get("especie"),
        genero=fila.get("genero"),
        linaje=fila.get("linaje"),
        patronus=fila.get("patronus"),
        animagus=fila.get("animagus"),
        fecha_nacimiento=fila.get("fecha_nacimiento"),
        lugar_nacimiento=fila.get("lugar_nacimiento"),
        pais_nacimiento=fila.get("pais_nacimiento"),
        medios=Medios(
            retrato=f"/media/{fila['retrato_sha']}" if fila.get("retrato_sha") else None,
            video=f"/media/{fila['video_sha']}" if fila.get("video_sha") else None,
            autorretrato=f"/media/{fila['autorretrato_sha']}" if fila.get("autorretrato_sha") else None,
        ),
        creado_en=fila["creado_en"],
        actualizado_en=fila["actualizado_en"],
        datos_origen=fila.get("datos_origen") or {},
        campos_editados=list(fila.get("campos_editados") or []),
        origen_actualizado_en=fila.get("origen_actualizado_en"),
    )


def _filtro_sql(filtro: FiltroPersonajes) -> tuple[str, list[object]]:
    """Construye el WHERE con parámetros enlazados, nunca con texto interpolado."""
    condiciones = ["NOT eliminado"]
    valores: list[object] = []
    if filtro.casa is not None:
        condiciones.append("casa = %s")
        valores.append(filtro.casa.value)
    if filtro.rol:
        condiciones.append("rol ILIKE %s")
        valores.append(f"%{filtro.rol}%")
    if filtro.q:
        condiciones.append(
            "(nombre ILIKE %s OR pais_nacimiento ILIKE %s OR lugar_nacimiento ILIKE %s "
            "OR EXISTS (SELECT 1 FROM unnest(alias) AS a WHERE a ILIKE %s))"
        )
        patron = f"%{filtro.q}%"
        valores.extend([patron, patron, patron, patron])
    return " AND ".join(condiciones), valores


class PersonajesPostgres:
    """Catálogo sobre PostgreSQL 16 con tipos compuestos, arrays y dominio."""

    def __init__(self, ajustes: Ajustes) -> None:
        """Guarda la cadena de conexión; cada operación abre y cierra su propia
        conexión.
        """
        self._dsn = ajustes.database_url

    def _conexion(self) -> psycopg.Connection[dict[str, Any]]:
        """Abre una conexión nueva con psycopg 3 que devuelve las filas como
        diccionarios.
        """
        return psycopg.connect(self._dsn, row_factory=dict_row)

    # --- Lectura -----------------------------------------------------------
    def obtener(self, personaje_id: UUID) -> Personaje | None:
        """``SELECT`` de la ficha activa por id, o ``None``."""
        with self._conexion() as conexion:
            fila = conexion.execute(
                f"SELECT {COLUMNAS} FROM personaje WHERE id = %s AND NOT eliminado",
                (personaje_id,),
            ).fetchone()
        return fila_a_personaje(fila) if fila else None

    def obtener_por_slug(self, slug: str) -> Personaje | None:
        """``SELECT`` de la ficha activa por slug, o ``None``."""
        with self._conexion() as conexion:
            fila = conexion.execute(
                f"SELECT {COLUMNAS} FROM personaje WHERE slug = %s AND NOT eliminado",
                (slug,),
            ).fetchone()
        return fila_a_personaje(fila) if fila else None

    def todas(self) -> list[Personaje]:
        """Todas las fichas activas ordenadas por nombre sin distinguir mayúsculas."""
        with self._conexion() as conexion:
            filas = conexion.execute(
                f"SELECT {COLUMNAS} FROM personaje WHERE NOT eliminado ORDER BY lower(nombre)"
            ).fetchall()
        return [fila_a_personaje(fila) for fila in filas]

    def listar(self, filtro: FiltroPersonajes) -> tuple[list[Personaje], int]:
        """Dos consultas: ``count(*)`` con el filtro y la página con ``ORDER BY``,
        ``LIMIT`` y ``OFFSET``.
        """
        donde, valores = _filtro_sql(filtro)
        orden = ORDENES.get(filtro.orden, ORDENES["nombre"])
        with self._conexion() as conexion:
            total = conexion.execute(
                f"SELECT count(*) AS total FROM personaje WHERE {donde}", valores
            ).fetchone()
            filas = conexion.execute(
                f"SELECT {COLUMNAS} FROM personaje WHERE {donde} ORDER BY {orden} LIMIT %s OFFSET %s",
                [*valores, filtro.tamano, (filtro.pagina - 1) * filtro.tamano],
            ).fetchall()
        return [fila_a_personaje(fila) for fila in filas], int(total["total"]) if total else 0

    def contar_por_casa(self) -> dict[str, int]:
        """``GROUP BY casa`` sobre las fichas activas."""
        with self._conexion() as conexion:
            filas = conexion.execute(
                "SELECT casa, count(*) AS total FROM personaje WHERE NOT eliminado GROUP BY casa"
            ).fetchall()
        return {fila["casa"]: int(fila["total"]) for fila in filas}

    # --- Escritura ---------------------------------------------------------
    def insertar(self, personaje: Personaje) -> Personaje:
        """``INSERT`` con varita y ubicación como tipos compuestos; 409
        ``CONFLICTO_SLUG`` si el slug existe.
        """
        if self.obtener_por_slug(personaje.slug) is not None:
            raise ApiError(
                "CONFLICTO_SLUG",
                f"Ya existe un personaje con el slug «{personaje.slug}».",
                409,
            )
        with self._conexion() as conexion:
            fila = conexion.execute(
                f"""
                INSERT INTO personaje
                    (id, slug, nombre, casa, rol, anio_nacimiento, fecha_nacimiento,
                     lugar_nacimiento, pais_nacimiento, origen_id, alias,
                     varita, ubicacion_muggle, especie, genero, linaje, patronus,
                     animagus, datos_origen)
                VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s,
                        %s::tipo_varita, %s::tipo_ubicacion, %s, %s, %s, %s, %s, %s)
                RETURNING {COLUMNAS}
                """,
                (
                    personaje.id,
                    personaje.slug,
                    personaje.nombre,
                    personaje.casa.value,
                    personaje.rol,
                    personaje.anio_nacimiento,
                    personaje.fecha_nacimiento,
                    personaje.lugar_nacimiento,
                    personaje.pais_nacimiento,
                    personaje.origen_id,
                    personaje.alias,
                    _varita_param(personaje.varita),
                    _ubicacion_param(personaje.ubicacion_muggle),
                    personaje.especie,
                    personaje.genero,
                    personaje.linaje,
                    personaje.patronus,
                    personaje.animagus,
                    Jsonb(personaje.datos_origen),
                ),
            ).fetchone()
        assert fila is not None
        return fila_a_personaje(fila)

    def actualizar(self, personaje_id: UUID, cambios: dict[str, object]) -> Personaje | None:
        """``UPDATE`` dinámico: convierte varita y ubicación a sus tipos compuestos y
        marca los campos editados.
        """
        if not cambios:
            return self.obtener(personaje_id)
        asignaciones: list[str] = []
        valores: list[object] = []
        for columna, valor in cambios.items():
            if columna == "varita":
                asignaciones.append("varita = %s::tipo_varita")
                valores.append(_varita_param(valor if isinstance(valor, Varita) else None))
            elif columna == "ubicacion_muggle":
                asignaciones.append("ubicacion_muggle = %s::tipo_ubicacion")
                valores.append(_ubicacion_param(valor if isinstance(valor, UbicacionMuggle) else None))
            elif columna == "casa" and isinstance(valor, Casa):
                asignaciones.append("casa = %s")
                valores.append(valor.value)
            else:
                asignaciones.append(f"{columna} = %s")
                valores.append(valor)
        marcados = sorted(set(cambios) & set(CAMPOS_EDITABLES))
        if marcados:
            # La marca por campo es lo que protege lo editado en la reimportación.
            asignaciones.append(
                "campos_editados = ARRAY(SELECT DISTINCT unnest(campos_editados || %s::text[]))"
            )
            valores.append(marcados)
        asignaciones.append("actualizado_en = now()")
        valores.append(personaje_id)
        with self._conexion() as conexion:
            fila = conexion.execute(
                f"UPDATE personaje SET {', '.join(asignaciones)} "
                f"WHERE id = %s AND NOT eliminado RETURNING {COLUMNAS}",
                valores,
            ).fetchone()
        return fila_a_personaje(fila) if fila else None

    def eliminar(self, personaje_id: UUID) -> Personaje | None:
        """Baja lógica con ``UPDATE``: marca ``eliminado`` y suelta las huellas de los
        medios.
        """
        with self._conexion() as conexion:
            fila = conexion.execute(
                f"""
                UPDATE personaje
                   SET eliminado = true, retrato_sha = NULL, video_sha = NULL,
                       autorretrato_sha = NULL, actualizado_en = now()
                 WHERE id = %s AND NOT eliminado
                RETURNING {COLUMNAS}
                """,
                (personaje_id,),
            ).fetchone()
        return fila_a_personaje(fila) if fila else None

    def asociar_medio(self, personaje_id: UUID, tipo: str, material: MaterialInfo) -> Personaje | None:
        """Registra la huella en ``material`` (sin duplicar) y la enlaza en la columna
        del medio.
        """
        columna = COLUMNA_MEDIO[tipo]
        with self._conexion() as conexion:
            # La FK de personaje apunta a material: primero la huella.
            conexion.execute(
                """
                INSERT INTO material (sha256, tipo, mime, bytes, duracion_s, ruta)
                VALUES (%s, %s, %s, %s, %s, %s)
                ON CONFLICT (sha256) DO NOTHING
                """,
                (
                    material.sha256,
                    material.tipo,
                    material.mime,
                    material.bytes,
                    material.duracion_s,
                    material.ruta,
                ),
            )
            fila = conexion.execute(
                f"UPDATE personaje SET {columna} = %s, actualizado_en = now() "
                f"WHERE id = %s AND NOT eliminado RETURNING {COLUMNAS}",
                (material.sha256, personaje_id),
            ).fetchone()
        return fila_a_personaje(fila) if fila else None

    def guardar_ubicacion(self, personaje_id: UUID, ubicacion: UbicacionMuggle) -> Personaje | None:
        """``UPDATE`` de ``ubicacion_muggle`` como valor ``tipo_ubicacion``."""
        with self._conexion() as conexion:
            fila = conexion.execute(
                f"UPDATE personaje SET ubicacion_muggle = %s::tipo_ubicacion, actualizado_en = now() "
                f"WHERE id = %s AND NOT eliminado RETURNING {COLUMNAS}",
                (_ubicacion_param(ubicacion), personaje_id),
            ).fetchone()
        return fila_a_personaje(fila) if fila else None

    def upsert_importado(self, personaje: Personaje, forzar_origen: bool = False) -> str:
        """UPSERT por slug con precedencia por campo (contrato 4.2).

        Lo marcado en ``campos_editados`` no se pisa salvo con
        ``forzar_origen``. Los medios y la ubicación no se tocan aquí: la
        importación solo rellena el retrato cuando está vacío.
        """
        campos = (
            "nombre",
            "casa",
            "rol",
            "anio_nacimiento",
            "fecha_nacimiento",
            "lugar_nacimiento",
            "pais_nacimiento",
            "alias",
            "varita",
            "especie",
            "genero",
            "linaje",
            "patronus",
            "animagus",
        )
        with self._conexion() as conexion:
            previo = conexion.execute(
                "SELECT campos_editados FROM personaje WHERE slug = %s", (personaje.slug,)
            ).fetchone()
            conservado = bool(
                previo
                and not forzar_origen
                and set(previo["campos_editados"] or []) & set(campos)
            )
            actualizaciones = []
            for campo in campos:
                if campo in ("casa",):
                    actualizaciones.append(
                        "casa = CASE WHEN NOT %(forzar)s AND 'casa' = ANY(personaje.campos_editados) "
                        "THEN personaje.casa ELSE EXCLUDED.casa END"
                    )
                elif campo == "varita":
                    actualizaciones.append(
                        "varita = CASE WHEN NOT %(forzar)s AND 'varita' = ANY(personaje.campos_editados) "
                        "THEN personaje.varita ELSE EXCLUDED.varita END"
                    )
                else:
                    actualizaciones.append(
                        f"{campo} = CASE WHEN NOT %(forzar)s AND '{campo}' = ANY(personaje.campos_editados) "
                        f"THEN personaje.{campo} ELSE EXCLUDED.{campo} END"
                    )
            fila = conexion.execute(
                f"""
                INSERT INTO personaje
                    (id, slug, nombre, casa, rol, anio_nacimiento, fecha_nacimiento,
                     lugar_nacimiento, pais_nacimiento, origen_id, alias,
                     varita, especie, genero, linaje, patronus, animagus,
                     datos_origen, origen_actualizado_en)
                VALUES (%(id)s, %(slug)s, %(nombre)s, %(casa)s, %(rol)s,
                        %(anio_nacimiento)s, %(fecha_nacimiento)s, %(lugar_nacimiento)s,
                        %(pais_nacimiento)s, %(origen_id)s, %(alias)s,
                        %(varita)s::tipo_varita, %(especie)s, %(genero)s, %(linaje)s,
                        %(patronus)s, %(animagus)s, %(datos_origen)s, now())
                ON CONFLICT (slug) DO UPDATE SET
                    {', '.join(actualizaciones)},
                    datos_origen = EXCLUDED.datos_origen,
                    origen_actualizado_en = now(),
                    campos_editados = CASE WHEN %(forzar)s THEN '{{}}'::text[]
                                           ELSE personaje.campos_editados END,
                    eliminado = false,
                    actualizado_en = now()
                RETURNING (xmax = 0) AS creado
                """,
                {
                    "id": personaje.id,
                    "slug": personaje.slug,
                    "nombre": personaje.nombre,
                    "casa": personaje.casa.value,
                    "rol": personaje.rol,
                    "anio_nacimiento": personaje.anio_nacimiento,
                    "fecha_nacimiento": personaje.fecha_nacimiento,
                    "lugar_nacimiento": personaje.lugar_nacimiento,
                    "pais_nacimiento": personaje.pais_nacimiento,
                    "origen_id": personaje.origen_id,
                    "alias": personaje.alias,
                    "varita": _varita_param(personaje.varita),
                    "especie": personaje.especie,
                    "genero": personaje.genero,
                    "linaje": personaje.linaje,
                    "patronus": personaje.patronus,
                    "animagus": personaje.animagus,
                    "datos_origen": Jsonb(personaje.datos_origen),
                    "forzar": forzar_origen,
                },
            ).fetchone()
        if fila and fila["creado"]:
            return "creado"
        return "conservado" if conservado else "actualizado"


class UsuariosPostgres:
    """Cuentas de la API en la tabla ``usuario``."""

    def __init__(self, ajustes: Ajustes) -> None:
        """Guarda la cadena de conexión; cada operación abre y cierra su propia
        conexión.
        """
        self._dsn = ajustes.database_url

    def _conexion(self) -> psycopg.Connection[dict[str, Any]]:
        """Abre una conexión nueva con psycopg 3 que devuelve las filas como
        diccionarios.
        """
        return psycopg.connect(self._dsn, row_factory=dict_row)

    def obtener_por_correo(self, correo: str) -> Usuario | None:
        """Busca la cuenta comparando ``lower(correo)``."""
        with self._conexion() as conexion:
            fila = conexion.execute(
                "SELECT id, correo, hash_clave, rol, creado_en FROM usuario WHERE lower(correo) = lower(%s)",
                (correo,),
            ).fetchone()
        if not fila:
            return None
        return Usuario(
            id=fila["id"],
            correo=fila["correo"],
            rol=fila["rol"],
            hash_clave=fila["hash_clave"],
            creado_en=fila["creado_en"],
        )

    def crear(self, usuario: Usuario) -> Usuario:
        """``INSERT`` de la cuenta; si el correo ya existe no hace nada."""
        with self._conexion() as conexion:
            conexion.execute(
                "INSERT INTO usuario (id, correo, hash_clave, rol) VALUES (%s, %s, %s, %s) "
                "ON CONFLICT (correo) DO NOTHING",
                (usuario.id, usuario.correo, usuario.hash_clave, usuario.rol.value),
            )
        return usuario

    def hay_usuarios(self) -> bool:
        """Indica si la tabla ``usuario`` tiene alguna fila."""
        with self._conexion() as conexion:
            fila = conexion.execute("SELECT 1 AS existe FROM usuario LIMIT 1").fetchone()
        return fila is not None


class ImportacionesPostgres:
    """Trabajos de ingesta con checkpoint persistente."""

    def __init__(self, ajustes: Ajustes) -> None:
        """Guarda la cadena de conexión; cada operación abre y cierra su propia
        conexión.
        """
        self._dsn = ajustes.database_url

    def _conexion(self) -> psycopg.Connection[dict[str, Any]]:
        """Abre una conexión nueva con psycopg 3 que devuelve las filas como
        diccionarios.
        """
        return psycopg.connect(self._dsn, row_factory=dict_row)

    @staticmethod
    def _fila(fila: dict[str, Any]) -> Importacion:
        """Convierte una fila de ``importacion`` en el modelo ``Importacion``."""
        return Importacion(
            id=fila["id"],
            iniciada_en=fila["iniciada_en"],
            finalizada_en=fila["finalizada_en"],
            ultima_pagina=fila["ultima_pagina"],
            registros=fila["registros"],
            descartados=fila["descartados"],
            estado=EstadoImportacion(fila["estado"]),
        )

    def crear(self, importacion: Importacion) -> Importacion:
        """``INSERT`` de la importación con su estado inicial."""
        with self._conexion() as conexion:
            conexion.execute(
                "INSERT INTO importacion (id, estado) VALUES (%s, %s)",
                (importacion.id, importacion.estado.value),
            )
        return importacion

    def obtener(self, importacion_id: UUID) -> Importacion | None:
        """Importación por id, o ``None``."""
        with self._conexion() as conexion:
            fila = conexion.execute(
                "SELECT * FROM importacion WHERE id = %s", (importacion_id,)
            ).fetchone()
        return self._fila(fila) if fila else None

    def actualizar(self, importacion_id: UUID, cambios: dict[str, object]) -> Importacion | None:
        """``UPDATE`` de las columnas indicadas y relectura de la fila."""
        campos = dict(cambios.items())
        if not campos:
            return self.obtener(importacion_id)
        asignaciones = ", ".join(f"{columna} = %s" for columna in campos)
        valores = list(campos.values())
        valores.append(importacion_id)
        with self._conexion() as conexion:
            conexion.execute(
                f"UPDATE importacion SET {asignaciones} WHERE id = %s", valores
            )
            fila = conexion.execute(
                "SELECT * FROM importacion WHERE id = %s", (importacion_id,)
            ).fetchone()
        return self._fila(fila) if fila else None

    def en_curso(self) -> Importacion | None:
        """La importación ``EN_CURSO`` más reciente, si existe."""
        with self._conexion() as conexion:
            fila = conexion.execute(
                "SELECT * FROM importacion WHERE estado = 'EN_CURSO' ORDER BY iniciada_en DESC LIMIT 1"
            ).fetchone()
        return self._fila(fila) if fila else None


class RevisionesPostgres:
    """Pendientes de revisión en la tabla ``revision_pendiente``."""

    def __init__(self, ajustes: Ajustes) -> None:
        """Guarda la cadena de conexión; cada operación abre y cierra su propia
        conexión.
        """
        self._dsn = ajustes.database_url

    def _conexion(self) -> psycopg.Connection[dict[str, Any]]:
        """Abre una conexión nueva con psycopg 3 que devuelve las filas como
        diccionarios.
        """
        return psycopg.connect(self._dsn, row_factory=dict_row)

    @staticmethod
    def _fila(fila: dict[str, Any]) -> Pendiente:
        """Convierte una fila de ``revision_pendiente`` en el modelo ``Pendiente``."""
        return Pendiente(
            id=fila["id"],
            personaje_id=fila["personaje_id"],
            campo=fila["campo"],
            valor_origen=fila["valor_origen"],
            valor_propuesto=fila["valor_propuesto"],
            motivo=MotivoRevision(fila["motivo"]),
            sugerencias=list(fila.get("sugerencias") or []),
            estado=EstadoRevision(fila["estado"]),
            resuelto_por=fila.get("resuelto_por"),
            resuelto_en=fila.get("resuelto_en"),
            creado_en=fila["creado_en"],
        )

    def guardar(self, pendiente: Pendiente) -> Pendiente:
        """``INSERT`` de la revisión; si ya hay una igual (personaje, campo, valor) no
        la duplica.
        """
        with self._conexion() as conexion:
            fila = conexion.execute(
                """
                INSERT INTO revision_pendiente
                    (id, personaje_id, campo, valor_origen, valor_propuesto, motivo, sugerencias)
                VALUES (%s, %s, %s, %s, %s, %s, %s)
                ON CONFLICT (personaje_id, campo, valor_origen) DO NOTHING
                RETURNING *
                """,
                (
                    pendiente.id,
                    pendiente.personaje_id,
                    pendiente.campo,
                    pendiente.valor_origen,
                    pendiente.valor_propuesto,
                    pendiente.motivo.value,
                    pendiente.sugerencias,
                ),
            ).fetchone()
            if fila is None:
                fila = conexion.execute(
                    "SELECT * FROM revision_pendiente "
                    "WHERE personaje_id = %s AND campo = %s "
                    "AND valor_origen IS NOT DISTINCT FROM %s",
                    (pendiente.personaje_id, pendiente.campo, pendiente.valor_origen),
                ).fetchone()
        assert fila is not None
        return self._fila(fila)

    def obtener(self, revision_id: UUID) -> Pendiente | None:
        """Revisión por id, o ``None``."""
        with self._conexion() as conexion:
            fila = conexion.execute(
                "SELECT * FROM revision_pendiente WHERE id = %s", (revision_id,)
            ).fetchone()
        return self._fila(fila) if fila else None

    def listar(
        self,
        personaje_id: UUID | None = None,
        estado: EstadoRevision | None = None,
    ) -> list[Pendiente]:
        """Revisiones filtradas por personaje y estado."""
        condiciones = ["true"]
        valores: list[object] = []
        if personaje_id is not None:
            condiciones.append("personaje_id = %s")
            valores.append(personaje_id)
        if estado is not None:
            condiciones.append("estado = %s")
            valores.append(estado.value)
        with self._conexion() as conexion:
            filas = conexion.execute(
                f"SELECT * FROM revision_pendiente WHERE {' AND '.join(condiciones)} "
                "ORDER BY creado_en",
                valores,
            ).fetchall()
        return [self._fila(fila) for fila in filas]

    def pendientes_de(self, personaje_id: UUID) -> list[Pendiente]:
        """Revisiones en estado ``PENDIENTE`` de un personaje."""
        return self.listar(personaje_id, EstadoRevision.PENDIENTE)

    def resolver(
        self,
        revision_id: UUID,
        estado: EstadoRevision,
        valor: str | None,
        usuario: str,
    ) -> Pendiente | None:
        """``UPDATE`` con el estado, el valor final, quién resolvió y cuándo."""
        with self._conexion() as conexion:
            fila = conexion.execute(
                """
                UPDATE revision_pendiente
                   SET estado = %s,
                       valor_propuesto = coalesce(%s, valor_propuesto),
                       resuelto_por = %s,
                       resuelto_en = now()
                 WHERE id = %s
                RETURNING *
                """,
                (estado.value, valor, usuario, revision_id),
            ).fetchone()
        return self._fila(fila) if fila else None


def _varita_param(varita: Varita | None) -> tuple[str | None, str | None, float | None] | None:
    """Tupla (madera, núcleo, longitud) para el tipo ``tipo_varita``; ``None`` si la
    varita está vacía.
    """
    if varita is None or not varita.util():
        return None
    return varita.madera, varita.nucleo, varita.longitud_cm


def _ubicacion_param(ubicacion: UbicacionMuggle | None) -> tuple[float, float, str] | None:
    """Tupla (latitud, longitud, nombre) para el tipo ``tipo_ubicacion``."""
    if ubicacion is None:
        return None
    return ubicacion.latitud, ubicacion.longitud, ubicacion.nombre_lugar


def slug_de_nombre(nombre: str) -> str:
    """Atajo usado por la importación cuando el origen no trae slug."""
    return slugify(nombre)


__all__ = [
    "ImportacionesPostgres",
    "PersonajesPostgres",
    "RevisionesPostgres",
    "UsuariosPostgres",
    "datetime",
    "fila_a_personaje",
]
