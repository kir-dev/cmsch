package hu.bme.sch.cmsch.component.pushnotification

import hu.bme.sch.cmsch.admin.dashboard.formElement
import hu.bme.sch.cmsch.component.form.FormElement
import hu.bme.sch.cmsch.component.form.FormElementType
import hu.bme.sch.cmsch.util.urlEncode

/**
 * The title, body, image and url fields of a push notification form, filled from [requestParams].
 * With a [prefix] the field names become e.g. `allTitle` instead of `title`.
 */
internal fun pushFields(requestParams: Map<String, String>, prefix: String = ""): List<FormElement> {
    fun field(name: String, label: String, note: String, required: Boolean): FormElement {
        val fieldName = if (prefix.isEmpty()) name else prefix + name.replaceFirstChar { it.uppercase() }
        return formElement(
            fieldName, label, FormElementType.TEXT,
            note = note,
            required = required,
            defaultValue = requestParams.getOrDefault(fieldName, ""),
        )
    }
    return listOf(
        field("title", "Cím", "Az értesítés címe", required = true),
        field("body", "Üzenet", "Az értesítés szövege", required = true),
        field("image", "Kép", "Az értesítésben megjelenő kép URL-je (opcionális)", required = false),
        field("url", "Link", "Ez a link nyílik meg, amikor a felhasználó az értesítésre kattint (opcionális)", required = false),
    )
}

/** Redirects back to [view], echoing the posted form values, with the number of devices reached as [card]'s message. */
internal fun pushSentRedirect(view: String, card: Int, count: Int, allRequestParams: Map<String, String>): String {
    val params = HashMap<String, String>()
    params.putAll(allRequestParams)
    params["message"] = "Értesítés elküldve $count eszközre"
    params["card"] = card.toString()
    return "redirect:/admin/control/$view?${params.urlEncode()}#${card}"
}
