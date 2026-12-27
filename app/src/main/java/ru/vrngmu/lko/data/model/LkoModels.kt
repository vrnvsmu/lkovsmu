package ru.vrngmu.lko.data.model

data class UserProfile(
    val fullName: String,
    val faculty: String,
    val group: String,
    val personalNumber: String = "",
    val course: Int = 3,
    val avatarUrl: String = ""
)

data class Grade(
    val disciplineName: String,
    val type: String, // "Экзамен", "Зачет", "Диф. зачет"
    val hours: String,
    val credits: String,
    val date: String,
    val gradeValue: String, // "Хорошо", "Отлично", "Зачтено"
    val teacher: String
)

data class SemesterGrades(
    val semesterNum: Int,
    val courseNum: Int,
    val grades: List<Grade>
)

data class GroupMate(
    val id: Long,
    val fullName: String,
    val group: String,
    val course: Int,
    val personalNumber: String,
    val departmentTitle: String,
    val status: String,
    val avatarUrl: String = ""
)

data class ScheduleEntry(
    val date: String,
    val dayOfWeek: String,
    val time: String,
    val type: String, // "Лекция", "Семинар", "Практическое занятие", "Экзамен"
    val discipline: String,
    val address: String,
    val room: String,
    val teacher: String,
    val department: String,
    val group: String = ""
)

data class UniversityOrder(
    val id: String,
    val number: String,
    val date: String,
    val title: String,
    val content: String
)

data class ServiceCategory(
    val title: String,
    val items: List<ServiceItem>
)

data class ServiceItem(
    val id: String,
    val title: String,
    val category: String,
    val description: String
)

data class NewsItem(
    val id: Long,
    val title: String,
    val date: String,
    val imageUrl: String,
    val fullText: String = ""
)

data class AppNotification(
    val id: String,
    val title: String,
    val message: String,
    val date: String,
    val isRead: Boolean
)
data class TeacherInfo(
    val id: String,
    val lastName: String = "",
    val firstName: String = "",
    val middleName: String = "",
    val fio: String = "",
    val departmentFio: String = "",
    val department: String = ""
)

