# Valefor — Guía de marca

Misma familia que Asmodeo, Bael y Astaroth: fondo casi negro, sigilo de la Goetia en un cuadrado redondeado,
wordmark en Cinzel e interfaz en Inter. Cada demonio tiene su acento propio:

| Proyecto | Acento primario | Acento secundario |
|---|---|---|
| Asmodeo | Carmesí `#DC2645` | Oro bruñido `#D4AF37` |
| Bael | Naranja forja `#FF6A1F` | Ámbar `#FFB020` |
| Astaroth | Amatista `#8B5CF6` | Ascua dorada `#F2B33D` |
| **Valefor** | **Jade espectral `#2DD4BF`** | **Bronce bruñido `#D9A45B`** |

## Paleta

| Nombre | Hex | Uso |
|---|---|---|
| **Obsidiana** | `#080D10` | Fondo raíz |
| **Guarida** | `#0F171B` | Tarjetas, paneles |
| **Cueva** | `#16232A` | Controles, inputs, botones secundarios (hover `#1D2E36`) |
| **Borde** | `#233840` | Bordes y separadores |
| **Texto** | `#E6F2EF` / `#8FA6A2` / `#5B716D` | Principal / secundario / atenuado |
| **Jade espectral** | `#2DD4BF` | Acento de marca: botón principal, foco, selección, progreso |
| **Jade claro** | `#99F6E4` | Resaltados |
| **Cian** | `#22D3EE` | Final del degradado del botón principal (jade → cian) |
| **Bronce bruñido** | `#D9A45B` | Títulos de sección en versalitas, puntos del sigilo |
| **Éxito** | `#4ADE80` | Sesión activa, completado |
| **Alerta** | `#FBBF24` | Sin sesión, avisos |
| **Peligro** | `#F87171` | Errores, cerrar sesión |

Fondo con un resplandor jade suave arriba a la izquierda (`Modifier.valeforBackdrop()`).

## Tipografía

| Uso | Fuente | Peso |
|---|---|---|
| Wordmark `VALEFOR`, títulos de pantalla | **Cinzel** | 600–700, espaciado amplio |
| Interfaz y texto | **Inter** | 400–700 |
| Nombres de archivo, rutas | Monoespaciada del sistema | 400 |

Títulos de sección: Inter 700, 11 sp, mayúsculas, espaciado 1.4 sp, color bronce (`SectionTitle`).

## Sigilo

Estilizado del sello de Valefor, duque de la Goetia que tienta a robar y actúa como "buen familiar":

- **Anillo** (texto claro): el sello.
- **Orejas de la bestia** (jade, con puntas de bronce): Valefor se representa como león con cabeza de asno.
- **Travesaño con garras** (jade, extremos de bronce).
- **Vara que baja en flecha** (jade) hacia la **bandeja** (texto claro): el botín que se lleva a casa. Es a la vez el gesto de descargar.

Cuadrícula 100×100. Las mismas rutas viven en:

- `assets/brand/sigil.svg` (maestro)
- `app/src/main/res/drawable/ic_launcher_foreground.xml` (icono adaptativo; también hay versión monocroma para iconos temáticos de Android 13+)
- `VfIcons.Sigil` en Compose

Si cambias el sigilo, cámbialo en los tres.

## Iconografía de la interfaz

Iconos propios en `VfIcons`: trazo de 1.8 sobre 24×24, extremos y uniones redondeados, el mismo lenguaje que el sigilo.
Descargar, Pegar, Enlace, Invocar (estrella), Rueda ritual (ajustes), Cerrar sesión, Papelera, Pila (carrusel), Play.

## Voz

Español, directo. Un toque temático en los títulos ("Invocar contenido", "Botín reciente", "Prudencia"),
nunca en los mensajes de error: esos dicen qué pasó y qué hacer.
