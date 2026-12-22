package main

// errorText es el texto en español de cada código de error de fail. La app tiene su propia traducción
// de cada código (app/src/main/res/values*/strings.xml, "api_error_<código>").
var errorText = map[string]string{
	"missing_token":         "Falta el token",
	"bad_token":             "Token de pruebas mal formado",
	"google_failed":         "No se pudo comprobar la cuenta de Google",
	"internal":              "Error del servidor",
	"bad_backup":            "Copia no válida",
	"bad_session":           "Sesión no válida",
	"bad_request":           "Petición no válida",
	"no_user":               "No hay nadie con ese código",
	"own_code":              "Ese es tu propio código",
	"group_name":            "Ponle un nombre al grupo",
	"no_group":              "No hay ningún grupo con ese código",
	"group_full":            "El grupo está lleno",
	"challenge_not_friend":  "Solo puedes retar a tus amigos",
	"challenge_exists":      "Ya tenéis un reto en marcha",
	"challenge_not_pending": "Ese reto ya no está pendiente",
	"nudge_not_friend":      "Solo puedes avisar a tus amigos",
	"not_found":             "no existe",
	"nudge_done":            "Ya ha completado el día",
	"nudge_already":         "Ya le has avisado hoy",
}
