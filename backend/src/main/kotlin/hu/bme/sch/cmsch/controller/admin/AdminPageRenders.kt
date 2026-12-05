package hu.bme.sch.cmsch.controller.admin

import hu.bme.sch.cmsch.component.login.CmschUser
import org.springframework.ui.Model

/**
 * Fills the overview4 model attributes every overview page sets and returns the view name.
 * [actions] are filtered by the user's permissions; [buttons] are put into the model as given.
 */
internal fun renderOverviewPage(
    model: Model,
    user: CmschUser,
    view: String,
    title: String,
    titleSingular: String,
    description: String,
    columns: Any,
    rows: Any,
    actions: List<ControlAction>,
    buttons: List<ButtonAction>,
): String {
    model.addAttribute("title", title)
    model.addAttribute("titleSingular", titleSingular)
    model.addAttribute("description", description)
    model.addAttribute("view", view)

    model.addAttribute("columnData", columns)
    model.addAttribute("tableData", rows)

    model.addAttribute("user", user)
    model.addAttribute("controlActions", actions.filter { it.permission.validate(user) })
    model.addAttribute("allControlActions", actions)
    model.addAttribute("buttonActions", buttons)

    return "overview4"
}

/**
 * Fills the details model attributes and returns the view name. [id] is left out when null (create, duplicate);
 * [data] is left out when [withData] is false.
 */
internal fun renderDetailsPage(
    model: Model,
    user: CmschUser,
    view: String,
    title: String,
    id: Int?,
    inputs: Any?,
    mappings: Any,
    data: Any?,
    editMode: Boolean,
    duplicateMode: Boolean = false,
    readOnly: Boolean = false,
    entityMode: Boolean = false,
    withData: Boolean = true,
): String {
    model.addAttribute("title", title)
    model.addAttribute("editMode", editMode)
    model.addAttribute("duplicateMode", duplicateMode)
    model.addAttribute("view", view)
    if (id != null)
        model.addAttribute("id", id)
    model.addAttribute("inputs", inputs)
    model.addAttribute("mappings", mappings)
    if (withData)
        model.addAttribute("data", data)
    model.addAttribute("user", user)
    model.addAttribute("readOnly", readOnly)
    model.addAttribute("entityMode", entityMode)

    return "details"
}
