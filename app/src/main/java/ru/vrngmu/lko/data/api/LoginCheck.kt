package ru.vrngmu.lko.data.api

import org.jsoup.Jsoup
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

internal class PortalStatus(val status: Int) : IOException()
internal class MissingLoginForm : IOException()

internal fun loginToken(html: String): String {
    val form = Jsoup.parse(html).selectFirst("form:has(input[name=password]):has(input[name=login])")
        ?: throw MissingLoginForm()
    return form.select("input[name=_token]").attr("value").takeIf { it.isNotBlank() }
        ?: throw MissingLoginForm()
}

// Diagnostics never include response text, account details or exception messages.
internal fun IOException.loginMessage(protocol: String): String = when (this) {
    is PortalStatus -> when (status) {
        401, 422 -> "Сервер отклонил запрос ($status). Проверьте данные для входа."
        419 -> "Срок действия формы истёк (419). Повторите вход."
        429 -> "Слишком много попыток (429). Повторите позже."
        in 300..399 -> "Портал перенаправил запрос за пределы разрешённого адреса ($status)."
        else -> "Портал вернул код $status по $protocol. Повторите позже."
    }
    is MissingLoginForm -> "На странице ВГМУ не найдена форма входа. Возможно, сайт изменился."
    is SSLException -> "Не удалось установить защищённое соединение. Проверьте дату и время устройства."
    is UnknownHostException -> "Не удалось найти lko.vrngmu.ru. Проверьте подключение и DNS."
    is SocketTimeoutException -> "Время ожидания ответа по $protocol истекло."
    is ConnectException -> "Не удалось подключиться к lko.vrngmu.ru по $protocol."
    else -> "Соединение с кабинетом по $protocol прервалось."
}

// Probes are anonymous. Once the form is enabled its client is fixed through submission.
internal suspend fun choosePortal(
    create: (Boolean) -> LkoNetworkClient = { LkoNetworkClient(it) }
): LkoNetworkClient? {
    for (http in listOf(false, true)) {
        val candidate = create(http)
        if (candidate.checkLoginPage() == null) return candidate
    }
    return null
}
