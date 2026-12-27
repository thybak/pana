package es.pana

internal data class Favorite(val alias: String, val phone: String, val user: String) {
    fun normalized() = Favorite(Command.clean(alias), phone.replace(" ", ""), user.trim())

    fun valid() = if (phone.isEmpty() && user.isEmpty()) alias.isEmpty()
        else alias.matches(Regex("[a-z ]{2,32}")) &&
            (phone.isEmpty() || phone.matches(Regex("\\+[1-9][0-9]{6,14}"))) &&
            (user.isEmpty() || user.matches(Regex("[a-zA-Z][a-zA-Z0-9_]{4,31}")))

    fun matches(command: Command) = command.value == alias &&
        (if (command.channel == "telegram") user else phone).isNotEmpty()
}

internal data class PhoneMatch(val name: String, val number: String) {
    fun matches(query: String): Boolean =
        matchesName(query) && number.matches(Regex("\\+?[0-9]{3,15}"))

    fun matchesName(query: String) = " ${Command.clean(name)} ".contains(" $query ")
}
