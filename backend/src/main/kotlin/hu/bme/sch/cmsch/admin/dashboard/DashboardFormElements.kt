package hu.bme.sch.cmsch.admin.dashboard

import hu.bme.sch.cmsch.component.form.FormElement
import hu.bme.sch.cmsch.component.form.FormElementType

/**
 * A field of a dashboard form card. Dashboard forms never validate the format, so the format regex is always `.*`
 * and the invalid format message is empty.
 */
fun formElement(
    fieldName: String,
    label: String,
    type: FormElementType,
    values: String = "",
    note: String = "",
    required: Boolean = false,
    permanent: Boolean = false,
    defaultValue: String = "",
    customType: String? = null,
) = FormElement(
    fieldName, label, type,
    ".*", "", values,
    note,
    required = required, permanent = permanent, defaultValue = defaultValue, customType = customType
)
