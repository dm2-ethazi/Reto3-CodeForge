"""Normalización de PotterDB al modelo canónico.

Las reglas son explícitas y están probadas una a una (contrato 6.2): no se
propagan nulos, la casa desconocida cae en ``Sin casa``, los alias se dividen y
deduplican, una varita sin datos útiles se guarda como ``NULL``, la longitud se
parsea a decimal (incluidas fracciones como ``9½``) y el HTML se limpia.

Un valor que no se puede normalizar sin dudas no se pierde: se guarda el valor
seguro en la ficha y el original viaja como ``Pendiente`` para que una persona
decida en el cliente de escritorio.
"""

from __future__ import annotations

import re
import unicodedata
from dataclasses import dataclass, field
from datetime import date, datetime
from typing import Any
from uuid import UUID, uuid4

from app.core.texto import limpiar_html, normalizar_alias, normalizar_espacios, slugify
from app.modelos.dominio import Casa, MotivoRevision, Pendiente, Personaje, Varita

ANIO_MIN = 1000
ANIO_MAX = 2026
# El contrato valida 10–40 cm al editar, pero PotterDB entrega fracciones como
# «9½» (9.5): se acepta cualquier medida positiva hasta 40 y lo demás se revisa.
LONGITUD_MIN = 0.0
LONGITUD_MAX = 40.0
MAX_ALIAS = 10
MAX_ALIAS_LARGO = 60
MAX_ESPECIE = 60
MAX_GENERO = 40
MAX_LINAJE = 40
MAX_PATRONUS = 60
MAX_ANIMAGUS = 60

# Países admitidos en el lugar de nacimiento; lo desconocido se revisa a mano.
PAISES = {
    "great britain": "Reino Unido",
    "united kingdom": "Reino Unido",
    "uk": "Reino Unido",
    "england": "Reino Unido",
    "scotland": "Reino Unido",
    "wales": "Reino Unido",
    "northern ireland": "Reino Unido",
    "ireland": "Irlanda",
    "united states": "Estados Unidos",
    "united states of america": "Estados Unidos",
    "usa": "Estados Unidos",
    "france": "Francia",
    "germany": "Alemania",
    "bulgaria": "Bulgaria",
    "romania": "Rumanía",
    "egypt": "Egipto",
    "greece": "Grecia",
    "italy": "Italia",
    "spain": "España",
    "portugal": "Portugal",
    "australia": "Australia",
    "new zealand": "Nueva Zelanda",
    "canada": "Canadá",
    "india": "India",
    "japan": "Japón",
    "china": "China",
    "brazil": "Brasil",
    "mexico": "México",
    "argentina": "Argentina",
    "south africa": "Sudáfrica",
    "norway": "Noruega",
    "sweden": "Suecia",
    "switzerland": "Suiza",
    "austria": "Austria",
    "belgium": "Bélgica",
    "netherlands": "Países Bajos",
    "poland": "Polonia",
    "russia": "Rusia",
    "turkey": "Turquía",
}
MAX_LUGAR = 120
MAX_PAIS = 60

# Especies que PotterDB trae en inglés, con su nombre canónico en castellano.
ESPECIES = {
    "human": "Humano",
    "humano": "Humano",
    "humana": "Humano",
    "half-human": "Medio humano",
    "medio humano": "Medio humano",
    "half-giant": "Medio gigante",
    "medio gigante": "Medio gigante",
    "giant": "Gigante",
    "gigante": "Gigante",
    "ghost": "Fantasma",
    "fantasma": "Fantasma",
    "house-elf": "Elfo doméstico",
    "house elf": "Elfo doméstico",
    "elfo doméstico": "Elfo doméstico",
    "elfo domestico": "Elfo doméstico",
    "goblin": "Duende",
    "duende": "Duende",
    "centaur": "Centauro",
    "centauro": "Centauro",
    "werewolf": "Hombre lobo",
    "hombre lobo": "Hombre lobo",
    "licántropo": "Hombre lobo",
    "licantropo": "Hombre lobo",
    "vampire": "Vampiro",
    "vampiro": "Vampiro",
    "veela": "Veela",
    "half-veela": "Medio veela",
    "medio veela": "Medio veela",
    "dementor": "Dementor",
    "poltergeist": "Poltergeist",
    "ogre": "Ogro",
    "ogro": "Ogro",
    "troll": "Trol",
    "trol": "Trol",
    "merpeople": "Sirena",
    "sirena": "Sirena",
    "unknown": "Desconocido",
    "desconocido": "Desconocido",
    "desconocida": "Desconocido",
}

# Valores que el anuario admite en el perfil; lo demás se revisa a mano.
_GENEROS = {"male": "Masculino", "female": "Femenino", "unknown": "Desconocido"}
_LINAJES = {
    "pure-blood": "Sangre pura",
    "half-blood": "Mestizo",
    "muggle-born": "Hijo de muggles",
    "squib": "Squib",
}
MAX_DESCRIPCION = 4000
MAX_NOMBRE = 80
MAX_MADERA = 40
MAX_NUCLEO = 60

_NUMERO = re.compile(r"(\d+(?:[.,]\d+)?)")
_ANIO = re.compile(r"\b(1\d{3}|20\d{2})\b")
_CASAS = {casa.value.casefold(): casa for casa in Casa}
_FRACCIONES = {"½": 0.5, "¼": 0.25, "¾": 0.75, "⅓": 1 / 3, "⅔": 2 / 3, "⅛": 0.125}
_DUDAS_ANIO = ("circa", "c.", "ca.", "aprox", "about", "around", "before", "after", "hacia", "~")

# Orden de peso: el primer cargo reconocido manda y, si hay categorías
# distintas en la misma ficha, se guarda la primera y se avisa.
_ROL_CLAVES: tuple[tuple[str, tuple[str, ...]], ...] = (
    (
        "Estudiante",
        ("student", "alumn", "pupil", "estudiante", "colegial", "aprendiz"),
    ),
    (
        "Profesor",
        (
            "professor",
            "teacher",
            "headmaster",
            "headmistress",
            "director",
            "directora",
            "instructor",
            "profesor",
            "profesora",
            "maestr",
            "tutor",
        ),
    ),
    (
        "Personal",
        (
            "keeper",
            "groundskeeper",
            "auror",
            "minister",
            "nurse",
            "librarian",
            "curator",
            "staff",
            "worker",
            "owner",
            "shop",
            "healer",
            "elf",
            "empleado",
            "funcionario",
            "guard",
            "blacksmith",
            "barman",
            "bartender",
            "portero",
        ),
    ),
)
ROLES_VALIDOS = ("Estudiante", "Profesor", "Personal")


@dataclass(slots=True)
class ResultadoNormalizacion:
    """Ficha canónica, dudas para revisar y motivo del descarte si no hay ficha."""

    personaje: Personaje | None
    pendientes: list[Pendiente] = field(default_factory=list)
    motivo: str | None = None


def _nfc(texto: str) -> str:
    """Forma Unicode NFC, para que una misma letra acentuada se guarde siempre igual."""
    return unicodedata.normalize("NFC", texto)


def _texto(valor: object) -> str | None:
    """Texto limpio (sin HTML, espacios colapsados, NFC) o ``None`` si queda vacío."""
    if not isinstance(valor, str):
        return None
    limpio = limpiar_html(valor)
    if not limpio:
        return None
    return _nfc(normalizar_espacios(limpio))


def _textos(valor: object) -> list[str]:
    """Lista de textos útiles de un campo de PotterDB (``jobs``, ``titles``)."""
    if isinstance(valor, str):
        unico = _texto(valor)
        return [unico] if unico else []
    if isinstance(valor, list):
        return [texto for texto in (_texto(elemento) for elemento in valor) if texto]
    return []


def _pendiente(
    personaje_id: UUID,
    campo: str,
    valor: str | None,
    propuesto: str | None,
    motivo: MotivoRevision,
    sugerencias: tuple[str, ...] | list[str] = (),
) -> Pendiente:
    """Crea un dato pendiente de revisión humana para un campo dudoso."""
    return Pendiente(
        personaje_id=personaje_id,
        campo=campo,
        valor_origen=valor,
        valor_propuesto=propuesto,
        motivo=motivo,
        sugerencias=list(sugerencias),
    )


def _casa(valor: object) -> tuple[Casa, bool]:
    """Casa del dominio y si el valor original era desconocido (dudoso)."""
    bruto = valor.strip() if isinstance(valor, str) else ""
    if not bruto:
        return Casa.SIN_CASA, False
    casa = _CASAS.get(bruto.casefold())
    if casa is None:
        return Casa.SIN_CASA, True
    return casa, False


def _anio(texto: str | None) -> tuple[int | None, MotivoRevision | None, str | None]:
    """Año único y fiable de un texto libre, o el motivo por el que no lo es."""
    if not texto:
        return None, None, None
    anios: list[int] = []
    for encontrado in _ANIO.findall(texto):
        numero = int(encontrado)
        if numero not in anios:
            anios.append(numero)
    if not anios:
        return None, None, None
    propuesto = str(anios[0])
    minusculas = texto.casefold()
    aproximado = any(marca in minusculas for marca in _DUDAS_ANIO)
    if len(anios) > 1:
        return None, MotivoRevision.AMBIGUO, propuesto
    if not ANIO_MIN <= anios[0] <= ANIO_MAX:
        return None, MotivoRevision.FUERA_DE_RANGO, propuesto
    if aproximado:
        return None, MotivoRevision.APROXIMADO, propuesto
    return anios[0], None, None


def _categoria_rol(texto: str) -> str | None:
    """Clasifica un texto de PotterDB en una categoría de rol por palabras clave;
    ``None`` si no encaja.
    """
    minusculas = texto.casefold()
    for categoria, claves in _ROL_CLAVES:
        if any(clave in minusculas for clave in claves):
            return categoria
    return None


def _rol(
    atributos: dict[str, Any],
) -> tuple[str | None, MotivoRevision | None, str | None, list[str]]:
    """Rol del dominio a partir de ``jobs`` y ``titles``."""
    cargos = [*_textos(atributos.get("jobs")), *_textos(atributos.get("titles"))]
    if not cargos:
        return None, None, None, []
    categorias: list[str] = []
    for cargo in cargos:
        categoria = _categoria_rol(cargo)
        if categoria and categoria not in categorias:
            categorias.append(categoria)
    if not categorias:
        # Ningún cargo reconocido: se conserva el texto y se pide revisión.
        return cargos[0][:40], MotivoRevision.DESCONOCIDO, ", ".join(cargos), list(ROLES_VALIDOS)
    if len(categorias) > 1:
        return categorias[0], MotivoRevision.AMBIGUO, ", ".join(cargos), categorias
    return categorias[0], None, None, []


def _numero_con_fraccion(texto: str) -> float | None:
    """Lee ``38``, ``9.5``, ``9,5``, ``9½`` y ``9 ½`` como número decimal."""
    limpio = texto.replace(",", ".")
    fraccion = 0.0
    for simbolo, valor in _FRACCIONES.items():
        if simbolo in limpio:
            fraccion = valor
            limpio = limpio.replace(simbolo, "")
            break
    encontrado = _NUMERO.search(limpio)
    if encontrado:
        base = float(encontrado.group(1))
    elif fraccion:
        base = 0.0
    else:
        return None
    numero = base + fraccion
    return numero if numero > 0 else None


def _longitud(valor: object) -> tuple[float | None, MotivoRevision | None, str | None]:
    """Longitud en centímetros dentro del rango del contrato."""
    if isinstance(valor, bool):
        return None, None, None
    if isinstance(valor, int | float):
        numero = float(valor)
        bruto = f"{numero:g}"
    elif isinstance(valor, str):
        bruto = valor.strip()
        if not bruto:
            return None, None, None
        leido = _numero_con_fraccion(bruto)
        if leido is None:
            return None, MotivoRevision.FORMATO, bruto
        numero = leido
    else:
        return None, None, None
    if not LONGITUD_MIN < numero <= LONGITUD_MAX:
        return None, MotivoRevision.FUERA_DE_RANGO, f"{numero:g}"
    return round(numero, 1), None, None


def normalizar_varita(
    wands: object,
    pendientes: list[Pendiente] | None = None,
    personaje_id: UUID | None = None,
) -> Varita | None:
    """Convierte la primera varita con datos útiles; si no hay, devuelve ``None``."""
    if not isinstance(wands, list):
        return None
    for candidata in wands:
        if not isinstance(candidata, dict):
            continue
        madera = _texto(candidata.get("wood"))
        nucleo = _texto(candidata.get("core"))
        if madera and len(madera) > MAX_MADERA and pendientes is not None and personaje_id:
            pendientes.append(
                _pendiente(
                    personaje_id,
                    "varitaMadera",
                    madera,
                    madera[:MAX_MADERA],
                    MotivoRevision.SOBRE_LIMITE,
                )
            )
            madera = madera[:MAX_MADERA]
        if nucleo and len(nucleo) > MAX_NUCLEO and pendientes is not None and personaje_id:
            pendientes.append(
                _pendiente(
                    personaje_id,
                    "varitaNucleo",
                    nucleo,
                    nucleo[:MAX_NUCLEO],
                    MotivoRevision.SOBRE_LIMITE,
                )
            )
            nucleo = nucleo[:MAX_NUCLEO]
        longitud, motivo, propuesto = _longitud(candidata.get("length"))
        if motivo is not None and pendientes is not None and personaje_id:
            pendientes.append(
                _pendiente(
                    personaje_id,
                    "varitaLongitudCm",
                    propuesto,
                    None,
                    motivo,
                )
            )
        varita = Varita(madera=madera, nucleo=nucleo, longitud_cm=longitud)
        if varita.util():
            return varita
    return None


def _limitado(
    valor: str | None,
    maximo: int,
    campo: str,
    pendientes: list[Pendiente],
    personaje_id: UUID,
) -> str | None:
    """Deja el texto si cabe en el campo; si no, se revisa a mano."""
    if not valor:
        return None
    if len(valor) <= maximo:
        return valor
    pendientes.append(
        _pendiente(personaje_id, campo, valor, None, MotivoRevision.SOBRE_LIMITE)
    )
    return None


def _valor_conocido(
    valor: str | None,
    tabla: dict[str, str],
    campo: str,
    pendientes: list[Pendiente],
    personaje_id: UUID,
) -> str | None:
    """Traduce a la forma canónica y avisa si PotterDB trae algo raro."""
    if not valor:
        return None
    canonico = tabla.get(valor.casefold())
    if canonico is not None:
        return canonico
    if len(valor) > MAX_GENERO:
        pendientes.append(
            _pendiente(personaje_id, campo, valor, None, MotivoRevision.SOBRE_LIMITE)
        )
        return None
    pendientes.append(
        _pendiente(
            personaje_id,
            campo,
            valor,
            None,
            MotivoRevision.AMBIGUO,
            sorted(set(tabla.values())),
        )
    )
    return None


def _perfil(
    atributos: dict[str, Any], pendientes: list[Pendiente], personaje_id: UUID
) -> dict[str, str | None]:
    """Especie, género, linaje, patronus y animago, cada uno en su campo."""
    return {
        "especie": _valor_conocido(
            _limitado(
                _texto(atributos.get("species")), MAX_ESPECIE, "especie", pendientes, personaje_id
            ),
            ESPECIES,
            "especie",
            pendientes,
            personaje_id,
        ),
        "genero": _valor_conocido(
            _texto(atributos.get("gender")), _GENEROS, "genero", pendientes, personaje_id
        ),
        "linaje": _valor_conocido(
            _texto(atributos.get("blood_status")), _LINAJES, "linaje", pendientes, personaje_id
        ),
        "patronus": _limitado(
            _texto(atributos.get("patronus")), MAX_PATRONUS, "patronus", pendientes, personaje_id
        ),
        "animagus": _limitado(
            _texto(atributos.get("animagus")), MAX_ANIMAGUS, "animagus", pendientes, personaje_id
        ),
    }


def _nacimiento(
    texto: str | None, pendientes: list[Pendiente], personaje_id: UUID
) -> tuple[date | None, str | None, str | None]:
    """Fecha, lugar y país del texto libre de nacimiento de PotterDB.

    PotterDB mezcla todo en un campo: ``31 July 1980, Godric's Hollow, West
    Country, England, Great Britain``. La fecha se lee si viene completa; el
    país se normaliza a su forma canónica y lo que queda es el lugar.
    """
    if not texto:
        return None, None, None
    partes = [parte.strip() for parte in texto.split(",") if parte.strip()]
    if len(partes) < 2:
        # Solo una fecha o un año: no hay lugar ni país que normalizar.
        return None, None, None

    fecha: date | None = None
    for formato in ("%d %B %Y", "%d %b %Y"):
        try:
            fecha = datetime.strptime(partes[0], formato).date()
            break
        except ValueError:
            continue
    resto = partes[1:] if fecha is not None or partes[0].isdigit() else partes

    candidato = resto[-1]
    pais = PAISES.get(candidato.casefold())
    lugar: str | None
    if pais is None and len(resto) == 1:
        # Un único lugar sin país: se guarda como lugar, sin avisar.
        lugar = candidato
    elif pais is None:
        pendientes.append(
            _pendiente(
                personaje_id,
                "paisNacimiento",
                candidato,
                None,
                MotivoRevision.AMBIGUO,
                sorted(set(PAISES.values())),
            )
        )
        lugar = ", ".join(resto)
    else:
        lugar = ", ".join(resto[:-1]) or None

    if lugar and len(lugar) > MAX_LUGAR:
        pendientes.append(
            _pendiente(personaje_id, "lugarNacimiento", lugar, None, MotivoRevision.SOBRE_LIMITE)
        )
        lugar = None
    if pais is not None and len(pais) > MAX_PAIS:
        pais = None
    return fecha, lugar, pais


def _alias(valores: object, pendientes: list[Pendiente], personaje_id: UUID) -> list[str]:
    """Un solo alias se guarda; con varios no se adivina y se revisan todos.

    PotterDB trae apodos de todo tipo: unos sirven y otros no. Cuando hay más de
    uno, la ficha se importa sin ninguno y cada valor se manda a revisión, para
    que se guarden solo los que elija una persona.
    """
    if not isinstance(valores, list):
        return []
    limpios = [_nfc(alias) for alias in normalizar_alias(valores)]
    if not limpios:
        return []
    if len(limpios) == 1:
        unico = limpios[0]
        if len(unico) <= MAX_ALIAS_LARGO:
            return [unico]
        # No se guarda un alias cortado a mitad de frase: se revisa a mano.
        pendientes.append(
            _pendiente(personaje_id, "alias", unico, None, MotivoRevision.SOBRE_LIMITE)
        )
        return []

    candidatos = limpios[:MAX_ALIAS]
    for alias in limpios:
        motivo = (
            MotivoRevision.SOBRE_LIMITE if len(alias) > MAX_ALIAS_LARGO
            else MotivoRevision.AMBIGUO
        )
        pendientes.append(
            _pendiente(personaje_id, "alias", alias, None, motivo, candidatos)
        )
    return []


def normalizar(registro: dict[str, Any]) -> ResultadoNormalizacion:
    """Devuelve la ficha canónica con sus dudas, o el motivo del descarte."""
    if not isinstance(registro, dict):
        return ResultadoNormalizacion(None, motivo="registro no es un objeto")
    atributos = registro.get("attributes")
    if not isinstance(atributos, dict):
        return ResultadoNormalizacion(None, motivo="registro sin atributos")

    nombre = _texto(atributos.get("name"))
    if not nombre or len(nombre) < 2:
        return ResultadoNormalizacion(None, motivo="sin nombre")

    personaje_id = uuid4()
    pendientes: list[Pendiente] = []

    if len(nombre) > MAX_NOMBRE:
        pendientes.append(
            _pendiente(
                personaje_id,
                "nombre",
                nombre,
                nombre[:MAX_NOMBRE],
                MotivoRevision.SOBRE_LIMITE,
            )
        )
        nombre = nombre[:MAX_NOMBRE]

    casa, casa_dudosa = _casa(atributos.get("house"))
    if casa_dudosa:
        pendientes.append(
            _pendiente(
                personaje_id,
                "casa",
                str(atributos.get("house")),
                None,
                MotivoRevision.DESCONOCIDO,
                [casa.value for casa in Casa],
            )
        )

    rol, motivo_rol, valor_rol, sugerencias_rol = _rol(atributos)
    if motivo_rol is not None:
        pendientes.append(
            _pendiente(
                personaje_id,
                "rol",
                valor_rol,
                rol,
                motivo_rol,
                sugerencias_rol,
            )
        )

    anio, motivo_anio, propuesto_anio = _anio(_texto(atributos.get("born")))
    if motivo_anio is not None:
        pendientes.append(
            _pendiente(
                personaje_id,
                "anioNacimiento",
                _texto(atributos.get("born")),
                propuesto_anio,
                motivo_anio,
            )
        )

    fecha_nacimiento, lugar_nacimiento, pais_nacimiento = _nacimiento(
        _texto(atributos.get("born")), pendientes, personaje_id
    )

    alias = _alias(atributos.get("alias_names") or [], pendientes, personaje_id)
    varita = normalizar_varita(atributos.get("wands"), pendientes, personaje_id)
    perfil = _perfil(atributos, pendientes, personaje_id)

    origen_id: UUID | None = None
    origen_bruto = registro.get("id")
    if isinstance(origen_bruto, str) and origen_bruto.strip():
        try:
            origen_id = UUID(origen_bruto.strip())
        except ValueError:
            pendientes.append(
                _pendiente(
                    personaje_id,
                    "origenId",
                    origen_bruto,
                    None,
                    MotivoRevision.FORMATO,
                )
            )
    elif origen_bruto is not None:
        pendientes.append(
            _pendiente(
                personaje_id,
                "origenId",
                str(origen_bruto),
                None,
                MotivoRevision.FORMATO,
            )
        )

    slug_origen = _texto(atributos.get("slug"))
    personaje = Personaje(
        id=personaje_id,
        slug=slugify(slug_origen or nombre),
        nombre=nombre,
        casa=casa,
        rol=rol,
        anio_nacimiento=anio,
        fecha_nacimiento=fecha_nacimiento,
        lugar_nacimiento=lugar_nacimiento,
        pais_nacimiento=pais_nacimiento,
        alias=alias,
        varita=varita,
        especie=perfil["especie"],
        genero=perfil["genero"],
        linaje=perfil["linaje"],
        patronus=perfil["patronus"],
        animagus=perfil["animagus"],
        origen_id=origen_id,
        datos_origen=registro,
    )
    return ResultadoNormalizacion(personaje, pendientes)
