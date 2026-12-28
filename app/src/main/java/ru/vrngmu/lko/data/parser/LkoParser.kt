package ru.vrngmu.lko.data.parser

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import ru.vrngmu.lko.data.model.*
import java.net.URLEncoder
import okhttp3.HttpUrl.Companion.toHttpUrl
import ru.vrngmu.lko.data.api.isPortal

object LkoParser {

    private val gson = Gson()

    fun getAvatarUrl(fullName: String): String {
        return try {
            val parts = fullName.split(" ").filter { it.isNotBlank() }
            if (parts.size >= 3) {
                val shortName = "${parts[0]} ${parts[1].take(1)}.${parts[2].take(1)}."
                "https://lko.vrngmu.ru/avatar?name=" + URLEncoder.encode(shortName, "UTF-8")
            } else if (parts.isNotEmpty()) {
                "https://lko.vrngmu.ru/avatar?name=" + URLEncoder.encode(parts[0], "UTF-8")
            } else ""
        } catch (e: Exception) {
            ""
        }
    }

    /**
     * Парсинг профиля пользователя
     */
    fun parseUserProfile(html: String): UserProfile {
        val doc: Document = Jsoup.parse(html)
        
        val fullName = doc.select(".tandem-profile-main-name").first()?.ownText()?.trim()
            ?.ifEmpty { doc.select(".tandem-profile-main-name").first()?.text()?.trim() }
            ?: ""

        var personalNumber = ""
        var course = 0
        var group = ""
        var faculty = ""

        val items = doc.select("div.w-full.pt-3")
        for (item in items) {
            val label = item.select("div.text-xs.text-gray-600").text().trim().lowercase()
            val value = item.select("div.font-semibold.text-sm.text-indigo-900, div.text-indigo-900").first()?.text()?.trim() ?: ""
            when {
                label.contains("личный номер") -> personalNumber = value
                label.contains("курс") -> course = value.toIntOrNull() ?: 0
                label.contains("группа") -> group = value
                label.contains("подразделение") || label.contains("факультет") -> faculty = value
            }
        }

        if (personalNumber.isEmpty()) {
            personalNumber = doc.select("div:contains(Личный номер) + div").first()?.text()?.trim() ?: ""
        }
        if (group.isEmpty()) {
            group = doc.select("div:contains(Группа) + div").first()?.text()?.trim() ?: ""
        }
        if (group.isBlank()) {
            group = doc.select("span.truncate").asSequence().map { it.text() }
                .firstOrNull { it.substringBefore('|').trim() == "Студент" && '|' in it }
                ?.substringAfter('|')?.trim().orEmpty()
        }
        if (faculty.isEmpty()) {
            faculty = doc.select("div:contains(Учебное подразделение) + div").first()?.text()?.trim() ?: ""
        }

        val avatarImg = doc.select("img[src*='avatar']").first()?.attr("src") ?: ""
        val avatarUrl = if (avatarImg.isNotEmpty()) avatarImg else getAvatarUrl(fullName)

        return UserProfile(
            fullName = fullName,
            faculty = faculty,
            group = group,
            course = course,
            personalNumber = personalNumber,
            avatarUrl = avatarUrl
        )
    }

    /**
     * Парсинг зачётной книжки: все 4 семестра
     */
    fun parseGrades(html: String): List<SemesterGrades> {
        val doc: Document = Jsoup.parse(html)
        val result = mutableListOf<SemesterGrades>()

        val courseBlocks = doc.select("div[x-show*='-course']")

        for (courseBlock in courseBlocks) {
            val showAttr = courseBlock.attr("x-show")
            val courseMatch = Regex("(\\d+)-course").find(showAttr)
            val courseNum = courseMatch?.groupValues?.get(1)?.toIntOrNull() ?: 1

            val semBlocks = courseBlock.select("div[x-data*='open']")

            for (semBlock in semBlocks) {
                val semHeader = semBlock.select(".cursor-pointer:contains(семестр)").first()?.text() ?: ""
                val semMatch = Regex("(\\d+)\\s*семестр").find(semHeader)
                val semInCourse = semMatch?.groupValues?.get(1)?.toIntOrNull() ?: 1

                val absoluteSemester = (courseNum - 1) * 2 + semInCourse

                val table = semBlock.select("table").first()
                if (table != null) {
                    val tbody = table.select("tbody").first()
                    if (tbody != null) {
                        val gradesList = mutableListOf<Grade>()
                        val rows = tbody.select("tr")

                        for (row in rows) {
                            val cols = row.select("td")
                            if (cols.size >= 6) {
                                val disciplineName = cols[0].text().trim()
                                val type = cols[1].text().trim()
                                val hours = cols[2].text().trim()
                                val credits = cols[3].text().trim()
                                val date = cols[4].text().trim()
                                val gradeValue = cols[5].text().trim()
                                val teacher = if (cols.size >= 7) cols[6].text().trim() else ""

                                if (disciplineName.isNotEmpty()) {
                                    gradesList.add(
                                        Grade(
                                            disciplineName = disciplineName,
                                            type = type,
                                            hours = hours,
                                            credits = credits,
                                            date = date,
                                            gradeValue = gradeValue,
                                            teacher = teacher
                                        )
                                    )
                                }
                            }
                        }

                        if (gradesList.isNotEmpty()) {
                            result.add(
                                SemesterGrades(
                                    semesterNum = absoluteSemester,
                                    courseNum = courseNum,
                                    grades = gradesList
                                )
                            )
                        }
                    }
                }
            }
        }

        if (result.isEmpty()) {
            val tables = doc.select("tbody")
            var autoSem = 1
            for (tbody in tables) {
                val gradesList = mutableListOf<Grade>()
                for (row in tbody.select("tr")) {
                    val cols = row.select("td")
                    if (cols.size >= 6) {
                        gradesList.add(
                            Grade(
                                disciplineName = cols[0].text().trim(),
                                type = cols[1].text().trim(),
                                hours = cols[2].text().trim(),
                                credits = cols[3].text().trim(),
                                date = cols[4].text().trim(),
                                gradeValue = cols[5].text().trim(),
                                teacher = if (cols.size >= 7) cols[6].text().trim() else ""
                            )
                        )
                    }
                }
                if (gradesList.isNotEmpty()) {
                    result.add(SemesterGrades(semesterNum = autoSem, courseNum = (autoSem + 1) / 2, grades = gradesList))
                    autoSem++
                }
            }
        }

        return result.distinctBy { it.semesterNum }.sortedBy { it.semesterNum }
    }

    /**
     * Парсинг состава группы из dashboard.html с генерацией ссылок на фото
     */
    fun parseGroupMates(html: String, http: Boolean = false): List<GroupMate> {
        val doc: Document = Jsoup.parse(html)
        val result = mutableListOf<GroupMate>()

        val origin = (if (http) "http://lko.vrngmu.ru" else "https://lko.vrngmu.ru").toHttpUrl()
        val livewireSection = doc.select("div[wire:initial-data*='groupMates']").first()
        if (livewireSection != null) {
            val initialData = livewireSection.attr("wire:initial-data")
            try {
                val jsonObject = gson.fromJson(initialData, JsonObject::class.java)
                val dataObj = jsonObject.getAsJsonObject("serverMemo")?.getAsJsonObject("data")
                    ?: jsonObject.getAsJsonObject("data")

                val groupMatesArray = dataObj?.getAsJsonArray("groupMates")
                if (groupMatesArray != null) {
                    for (item in groupMatesArray) {
                        val mateObj = item.asJsonObject
                        val name = mateObj.get("full_name")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
                        result.add(
                            GroupMate(
                                id = mateObj.get("id")?.asLong ?: 0L,
                                fullName = name,
                                group = mateObj.get("group")?.takeIf { it.isJsonPrimitive }?.asString ?: "",
                                course = mateObj.get("course")?.asInt ?: 0,
                                personalNumber = mateObj.get("personal_number")?.takeIf { it.isJsonPrimitive }?.asString ?: "",
                                departmentTitle = mateObj.get("department_title")?.takeIf { it.isJsonPrimitive }?.asString ?: "",
                                status = mateObj.get("status")?.takeIf { it.isJsonPrimitive }?.asString ?: "",
                                avatarUrl = mateObj.get("photo_url")?.takeIf { it.isJsonPrimitive }
                                    ?.asString?.takeIf { it.isNotBlank() }?.let(origin::resolve)
                                    ?.takeIf { it.isPortal(http) && it.encodedPath != "/avatar" }
                                    ?.toString().orEmpty()
                            )
                        )
                    }
                }
            } catch (e: Exception) {
            }
        }

        if (result.isEmpty()) {
            val tableRows = doc.select("table tbody tr")
            var autoId = 1L
            for (row in tableRows) {
                val cols = row.select("td")
                if (cols.size >= 2) {
                    val name = cols[1].text().trim()
                    if (name.isNotEmpty() && !name.contains("ФИО")) {
                        result.add(
                            GroupMate(
                                id = autoId++,
                                fullName = name,
                                group = "",
                                course = 0,
                                personalNumber = "",
                                departmentTitle = "",
                                status = "",
                                avatarUrl = getAvatarUrl(name)
                            )
                        )
                    }
                }
            }
        }

        return result
    }

    /**
     * Парсинг новостей
     */
    fun parseNews(html: String): List<NewsItem> {
        val doc: Document = Jsoup.parse(html)
        val newsList = mutableListOf<NewsItem>()

        val newsElements = doc.select("a[href*='/news/show/']")
        for (el in newsElements) {
            val href = el.attr("href")
            val idMatch = Regex("/news/show/(\\d+)").find(href)
            val id = idMatch?.groupValues?.get(1)?.toLongOrNull() ?: 0L

            val title = el.select("p").first()?.text()?.trim() ?: el.text().trim()
            val date = el.select("div.text-slate-900.text-xs").text().trim()
            val imgUrl = el.select("img").attr("src")

            val fullText = "Полный текст новости доступен в кабинете ВГМУ."

            if (title.isNotEmpty()) {
                newsList.add(
                    NewsItem(
                        id = id,
                        title = title,
                        date = date,
                        imageUrl = imgUrl,
                        fullText = fullText
                    )
                )
            }
        }

        return newsList.distinctBy { it.id }
    }

    /**
     * Парсинг приказов
     */
    fun parseOrders(html: String): List<UniversityOrder> {
        val doc: Document = Jsoup.parse(html)
        val orders = mutableListOf<UniversityOrder>()

        val rows = doc.select("tbody tr")
        var idCounter = 1
        for (row in rows) {
            val cols = row.select("td")
            if (cols.size >= 3) {
                val num = cols[1].text().trim()
                val date = cols[0].text().trim()
                val title = cols[2].text().trim()
                val content = if (cols.size >= 4) cols[3].text().trim() else "Содержание не указано"

                if (title.isNotEmpty()) {
                    orders.add(
                        UniversityOrder(
                            id = (idCounter++).toString(),
                            number = num,
                            date = date,
                            title = title,
                            content = content
                        )
                    )
                }
            }
        }

        return orders
    }

    /**
     * Парсинг услуг и заявлений
     */
    fun parseServices(html: String): List<ServiceCategory> {
        val doc: Document = Jsoup.parse(html)
        val services = doc.select("div.py-5.border-b[x-data]").mapIndexedNotNull { index, block ->
            val title = block.selectFirst("div.cursor-pointer div.font-semibold")
                ?.text()?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapIndexedNotNull null
            val department = block.selectFirst("div:containsOwn(Отв. подразделение)")
                ?.text()?.substringAfter(':')?.trim().orEmpty().ifBlank { "Услуги ВГМУ" }
            ServiceItem(index.toString(), title, department, "")
        }
        return services.groupBy { it.category }.map { (title, items) -> ServiceCategory(title, items) }
    }

    // Monthly list responses are flat. Older weekly grids group lessons by day and slot.
    fun parseScheduleEvents(eventsJson: JsonElement?): List<ScheduleEntry> {
        val result = mutableListOf<ScheduleEntry>()
        if (eventsJson == null) return result
        val days = when {
            eventsJson.isJsonArray -> JsonObject().apply {
                add("", com.google.gson.JsonArray().apply { add(eventsJson) })
            }
            eventsJson.isJsonObject -> eventsJson.asJsonObject
            else -> return result
        }
        for ((dayLabel, dayValue) in days.entrySet()) {
            val lessonGroups: Collection<JsonElement> = when {
                dayValue.isJsonArray -> dayValue.asJsonArray.toList()
                dayValue.isJsonObject -> dayValue.asJsonObject.entrySet().map { it.value }
                else -> emptyList()
            }

            for (group in lessonGroups) {
                if (!group.isJsonArray) continue
                for (lessonEl in group.asJsonArray) {
                    if (!lessonEl.isJsonObject) continue
                    val lesson = lessonEl.asJsonObject

                    val discipline = lesson.get("discipline")?.takeIf { it.isJsonPrimitive }?.asString ?: continue
                    val startTime = lesson.get("startTime")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
                    val endTime = lesson.get("endTime")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
                    val date = lesson.get("date")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
                    val dayWeek = lesson.get("dayWeek")?.takeIf { it.isJsonPrimitive }?.asString ?: dayLabel
                    val groupType = lesson.get("groupType")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
                    val classroom = lesson.get("classroom")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
                    val groupName = lesson.get("group")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
                    val address = lesson.get("address")?.takeIf { it.isJsonPrimitive }?.asString ?: ""

                    val teachersList = mutableListOf<String>()
                    val departmentsList = mutableListOf<String>()
                    val teachersEl = lesson.get("teachers")
                    if (teachersEl != null) {
                        if (teachersEl.isJsonObject) {
                            for ((_, tVal) in teachersEl.asJsonObject.entrySet()) {
                                if (tVal.isJsonObject) {
                                    val tObj = tVal.asJsonObject
                                    val fio = tObj.get("fio")?.takeIf { it.isJsonPrimitive }?.asString?.trim() ?: ""
                                    val dept = tObj.get("department")?.takeIf { it.isJsonPrimitive }?.asString?.trim() ?: ""
                                    if (fio.isNotEmpty()) teachersList.add(fio)
                                    if (dept.isNotEmpty()) departmentsList.add(dept)
                                } else if (tVal.isJsonPrimitive) {
                                    val str = tVal.asString.trim()
                                    if (str.isNotEmpty()) teachersList.add(str)
                                }
                            }
                        } else if (teachersEl.isJsonArray) {
                            for (tItem in teachersEl.asJsonArray) {
                                if (tItem.isJsonObject) {
                                    val tObj = tItem.asJsonObject
                                    val fio = tObj.get("fio")?.takeIf { it.isJsonPrimitive }?.asString?.trim() ?: ""
                                    val dept = tObj.get("department")?.takeIf { it.isJsonPrimitive }?.asString?.trim() ?: ""
                                    if (fio.isNotEmpty()) teachersList.add(fio)
                                    if (dept.isNotEmpty()) departmentsList.add(dept)
                                } else if (tItem.isJsonPrimitive) {
                                    val str = tItem.asString.trim()
                                    if (str.isNotEmpty()) teachersList.add(str)
                                }
                            }
                        }
                    }

                    val teacher = teachersList.distinct().joinToString(", ")
                    val department = departmentsList.distinct().joinToString(", ")

                    result.add(
                        ScheduleEntry(
                            date = date,
                            dayOfWeek = dayWeek,
                            time = if (startTime.isNotEmpty() || endTime.isNotEmpty())
                                "$startTime - $endTime" else "",
                            type = groupType,
                            discipline = discipline,
                            address = address,
                            room = classroom,
                            teacher = teacher,
                            department = department,
                            group = groupName
                        )
                    )
                }
            }
        }

        return result.sortedWith(compareBy({ it.date }, { it.time }))
    }
}



    /**
     * Парсинг списка преподавателей из serverMemo.data.teachersList
     * (компонент schedule-teacher-grid).
     */
    fun parseTeachersList(json: JsonElement?): List<TeacherInfo> {
        val result = mutableListOf<TeacherInfo>()
        if (json == null || !json.isJsonObject) return result
        for ((id, el) in json.asJsonObject.entrySet()) {
            if (el.isJsonObject) {
                val obj = el.asJsonObject
                result.add(
                    TeacherInfo(
                        id = id,
                        fio = obj.get("fio")?.takeIf { it.isJsonPrimitive }?.asString ?: "",
                        department = obj.get("department")?.takeIf { it.isJsonPrimitive }?.asString ?: "",
                        departmentFio = obj.get("departmentFio")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
                    )
                )
            }
        }
        return result.sortedBy { it.fio }
    }

    /**
     * Парсинг списка групп из serverMemo.data.groupList
     * (компонент schedule-group-grid).
     */
    fun parseGroupList(json: JsonElement?): List<String> {
        val result = mutableListOf<String>()
        if (json == null) return result
        if (json.isJsonArray) {
            for (el in json.asJsonArray) {
                if (el.isJsonPrimitive) {
                    val s = el.asString.trim()
                    if (s.isNotEmpty()) result.add(s)
                }
            }
        } else if (json.isJsonObject) {
            for ((key, el) in json.asJsonObject.entrySet()) {
                if (el.isJsonPrimitive) {
                    val s = el.asString.trim()
                    if (s.isNotEmpty()) result.add(s)
                } else {
                    val s = key.trim()
                    if (s.isNotEmpty()) result.add(s)
                }
            }
        }
        return result.distinct().sorted()
    }