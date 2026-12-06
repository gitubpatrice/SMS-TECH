# Política de privacidad — SMS Tech

_Última actualización: 5 de diciembre de 2026_ · 🇬🇧 [English](PRIVACY.md) · 🇫🇷 [Français](PRIVACY.fr.md) · 🇩🇪 [Deutsch](PRIVACY.de.md) · 🇮🇹 [Italiano](PRIVACY.it.md)

> **Traducción.** Esta traducción al español se facilita a título informativo. Solo las versiones
> [inglesa](PRIVACY.md) y [francesa](PRIVACY.fr.md) de esta política hacen fe; en caso de
> discrepancia, prevalecen las versiones inglesa y francesa.

SMS Tech (`com.filestech.sms`) forma parte de la suite **Files Tech**, editada por **Patrice
Haltaya**. Véanse también las [condiciones de uso](TERMS.es.md).

## Lo que recopilamos

**Nada.** SMS Tech no recopila ni agrega ningún dato personal, y no envía nada al desarrollador. Un
mensaje solo sale de su teléfono si usted lo envía, o mediante una función que usted ha activado o
confirmado: las funciones de emergencia y la denuncia al 33700, descritas más abajo.

Ningún SDK de analítica, ningún notificador de fallos, ningún endpoint de telemetría, ningún
identificador publicitario, ninguna biblioteca de fingerprinting. El binario no contiene ningún
código de rastreo de terceros.

## Lo que permanece en su dispositivo

- Sus SMS y MMS, en una base de datos Room cifrada (SQLCipher) protegida por una clave envuelta por
  el AndroidKeyStore.
- Los metadatos de las conversaciones (borradores, fijación, archivado, caja fuerte, preferencias
  por conversación).
- Los ajustes, en Android DataStore Preferences.
- Un hash con sal PBKDF2-HMAC-SHA512 de su código PIN (el PIN nunca se almacena en claro).
- Los archivos adjuntos MMS que pueda haber, en `<files>/mms_attachments/`.
- Los PDF de conversación que se hayan generado localmente, en `<files>/exports/`.
- Si los configura, sus contactos de emergencia y los ajustes del modo emergencia y de Safety call.

Como toda aplicación de SMS predeterminada, SMS Tech también escribe sus mensajes en el almacén de
mensajes del sistema de Android, que los conserva con independencia de la aplicación.

La copia de seguridad del sistema de Android está **desactivada**: estos datos no se envían ni a
Google Drive ni en una transferencia de dispositivo sin su consentimiento explícito.

## Red

SMS Tech no realiza ninguna solicitud de red. Desde la 1.28.13, ni siquiera tiene ya el permiso
`INTERNET`: su proceso no puede abrir ninguna conexión de red. Los MMS se encaminan a través del
servicio MMS de Android, que se comunica con el MMSC de su operador cuando usted envía o recibe uno.
Ninguna comprobación de actualizaciones, ninguna configuración remota, ningún ping analítico.

Los mensajes que usted envía pasan por la red de su operador, como con cualquier aplicación de SMS.
El desarrollador nunca los recibe.

## Funciones de emergencia (inactivas mientras usted no las active)

- **Modo emergencia.** Cuando mantiene pulsado el botón de emergencia tres segundos, SMS Tech envía
  un SMS a los contactos de emergencia que **usted** ha elegido. Si ha concedido el permiso de
  ubicación, precisa o aproximada, y ha dejado «incluir mi ubicación» (activado de forma
  predeterminada en este modo), la aplicación pide a Android **una** posición en ese momento:
  reutiliza una posición de menos de cinco minutos de antigüedad si Android dispone de ella; si no,
  espera una nueva lectura durante ocho segundos como máximo y, en su defecto, reutiliza la última
  posición conocida si tiene menos de treinta minutos de antigüedad. Ningún seguimiento en segundo
  plano ni continuo. La posición se añade al SMS en forma de enlace `https://maps.google.com/?q=…`;
  cuando solo es aproximada, Android la desplaza unos dos kilómetros y el SMS lo indica con
  «(+/-N km)» después del enlace. Si un contacto abre ese enlace, es su navegador el que se comunica
  con Google Maps; la aplicación, por su parte, no envía nada a Google. Si la ubicación se deniega o
  no está disponible, el SMS lo indica y se envía sin coordenadas.
- **Safety call.** Si no utiliza la aplicación antes del plazo que ha fijado, SMS Tech envía un SMS
  de comprobación a los mismos contactos. No contiene ninguna posición.
- **Llamada de emergencia.** Los botones de llamada de la pantalla de emergencia proponen los
  números de emergencia del país en el que su teléfono está registrado en la red (el 112 figura
  siempre). Un botón abre el marcador telefónico ya rellenado, que no requiere ningún permiso:
  Android solo permite a la aplicación de teléfono llamar directamente a un número de emergencia. El
  permiso de llamada (`CALL_PHONE`) solo lo solicita «Llamar a un ser querido», que entonces llama
  directamente a su contacto de Safety call; si lo deniega, se abre el marcador en su lugar. El
  acceso directo en la pantalla de bloqueo abre siempre el marcador telefónico.
- Ninguna de estas funciones se ejecuta en la sesión señuelo abierta por el código de pánico.
- Estos mensajes son SMS ordinarios: su operador puede cobrarlos según su plan.

## Denuncia de un SMS fraudulento al 33700 (Francia)

El 33700 es el servicio de los operadores móviles franceses contra los SMS no deseados. En un SMS
recibido en una tarjeta SIM francesa (territorios de ultramar incluidos), el menú ⋮ del mensaje y
la ventana «¿Por qué este aviso?» del aviso «Posiblemente fraudulento» ofrecen **Denunciar al
33700**. Nada se envía por sí solo:

- Una confirmación indica primero lo que se va a enviar. Solo después de que usted confirme, SMS
  Tech envía el texto de ese SMS al 33700, desde la tarjeta SIM que lo recibió (desde la SIM de SMS
  de Android si esta no se conoce), sin su firma.
- El 33700 pide después el número del remitente, y luego la fecha y la hora de recepción del
  mensaje. SMS Tech prepara estas tres respuestas encima del campo de escritura; cada una solo se
  envía si usted la toca y la envía. Las respuestas preparadas solo se guardan en memoria, nunca se
  escriben en el teléfono, y desaparecen tras «Hecho», al cabo de 24 horas o si Android detiene la
  aplicación.
- La denuncia y las respuestas son SMS ordinarios: pasan por la red de su operador hasta el 33700,
  que los trata según las condiciones de los operadores. El desarrollador nunca los recibe. La
  conversación con el 33700 permanece en SMS Tech como cualquier otra, y usted puede eliminarla.
- Según la CNIL, el 33700 es gratuito con Bouygues Telecom, Orange y SFR; con otros operadores,
  cada SMS puede cobrarse como un SMS ordinario. Fuera de la Francia metropolitana, Android puede
  preguntar primero si enviar a un número corto que puede tener coste.
- No disponible en la caja fuerte, en la sesión señuelo, ni para un MMS o un mensaje que usted haya
  enviado.

## Permisos

Consulte [PERMISSIONS.md](PERMISSIONS.md) para ver la justificación de cada permiso.

## Sus derechos

El desarrollador no recibe ningún dato personal de la aplicación: no hay nada que consultar,
rectificar o suprimir por su parte. Una denuncia que usted haya enviado al 33700 la conserva ese
servicio, según las condiciones de los operadores. Para borrar sus datos en SMS Tech: desinstale la
aplicación (Android elimina sus datos automáticamente) o utilice **Ajustes → Eliminar todos mis
datos**, que borra la base de datos cifrada, los alias del Keystore, los archivos adjuntos en caché
y los PDF exportados. Los mensajes conservados por el almacén de mensajes del sistema de Android se
gestionan desde Android o desde cualquier aplicación de SMS.

## Contacto

Para cualquier pregunta: **contact@files-tech.com**.

El editor no recibe ningún dato de la aplicación. Solo le llega un correo que usted decida
escribirle: solo sirve para responderle, se conserva el tiempo del intercambio y después se borra.
Puede solicitar el acceso a él o su supresión en la misma dirección, y reclamar ante la CNIL, la
autoridad francesa de protección de datos (www.cnil.fr), si considera que no se respetan sus
derechos.
