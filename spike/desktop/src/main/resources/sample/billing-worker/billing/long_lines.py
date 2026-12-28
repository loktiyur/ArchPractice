"""Export helpers. The next line is about 500 characters long."""

EXPORT_ROW = dict(field_1="value-1", field_2="value-2", field_3="value-3", field_4="value-4", field_5="value-5", field_6="value-6", field_7="value-7", field_8="value-8", field_9="value-9", field_10="value-10", field_11="value-11", field_12="value-12", field_13="value-13", field_14="value-14", field_15="value-15", field_16="value-16", field_17="value-17", field_18="value-18", field_19="value-19", field_20="value-20", field_21="value-21", field_22="value-22", field_23="value-23", field_24="value-24")


def row_keys() -> list[str]:
    return sorted(EXPORT_ROW)  # stable order for CSV headers
