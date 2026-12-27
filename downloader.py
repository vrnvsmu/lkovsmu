import os
import re
from urllib.parse import urljoin, urlparse
import getpass
import requests
from bs4 import BeautifulSoup

class PortalSession(requests.Session):
    def send(self, request, **kwargs):
        url = urlparse(request.url)
        if url.scheme != "https" or url.netloc != "lko.vrngmu.ru":
            raise requests.RequestException("Разрешён только защищённый адрес кабинета")
        kwargs["timeout"] = 20
        response = super().send(request, **kwargs)
        response.raise_for_status()
        return response


def main():
    print("Скрипт сохраняет персональные данные в lko_pages. Не публикуйте эту папку.")
    print("Потребуется установить библиотеки: pip install requests beautifulsoup4\n")

    email = input("Введите ваш E-mail (логин): ")
    password = getpass.getpass("Введите ваш пароль: ")

    session = PortalSession()
    # Установим юзер-агент для стабильности
    session.headers.update({
        'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36'
    })

    login_url = "https://lko.vrngmu.ru/login"

    try:
        # Шаг 1: Получаем страницу входа для извлечения CSRF-токена
        print("\n[1/4] Подключение к странице входа...")
        r_get = session.get(login_url)
        if r_get.status_code != 200:
            print(f"Ошибка при подключении к сайту: статус {r_get.status_code}")
            return

        soup = BeautifulSoup(r_get.text, 'html.parser')
        token_input = soup.find('input', {'name': '_token'})
        if not token_input:
            print("Не удалось найти CSRF-токен (_token) на странице входа.")
            return
        
        token = token_input.get('value')

        # Шаг 2: Авторизация
        print("[2/4] Отправка запроса на авторизацию...")
        payload = {
            '_token': token,
            'login': email,
            'password': password,
        }

        # Добавим заголовки Referer и Origin для корректного прохождения CSRF/Session проверок
        post_headers = {
            'Referer': login_url,
            'Origin': 'https://lko.vrngmu.ru'
        }

        r_post = session.post(login_url, data=payload, headers=post_headers, allow_redirects=True)
        
        # Проверяем успешность входа
        # Если мы все еще на странице login и там есть слово "Вход в систему", значит пароль неверный
        if urlparse(r_post.url).path.rstrip("/") == "/login" or BeautifulSoup(r_post.text, "html.parser").select_one("input[type=password]"):
            print("Ошибка: Не удалось войти.")
            # Попробуем найти причину ошибки на странице
            post_soup = BeautifulSoup(r_post.text, 'html.parser')
            error_msg = ""
            # Ищем элементы с красным или розовым текстом, которые часто выводят ошибки валидации
            for err in post_soup.find_all(class_=re.compile(r"text-(red|rose|pink|danger)")):
                text = err.get_text(strip=True)
                if text and len(text) < 150:  # чтобы не брать огромные блоки
                    error_msg = text
                    break
            
            if error_msg:
                print(f"Детали ошибки с сайта: {error_msg}")
            else:
                # Попробуем найти любой блок с текстом ошибок (например, Laravel Jetstream)
                error_list = post_soup.find("ul", class_=re.compile(r"error"))
                if error_list:
                    print(f"Детали ошибки: {error_list.get_text(strip=True)}")
                else:
                    print("Причина: Неверный логин или пароль, либо сайт заблокировал автоматический запрос (нужен Referer/Origin).")
            return

        print(f"Успешный вход! Текущий адрес: {r_post.url}")

        # Шаг 3: Создаем папку для сохранения страниц
        output_dir = "lko_pages"
        os.makedirs(output_dir, exist_ok=True)
        
        # Сохраняем главную страницу
        main_page_path = os.path.join(output_dir, "index.html")
        with open(main_page_path, "w", encoding="utf-8") as f:
            f.write(r_post.text)
        print(f"Сохранена главная страница: {main_page_path}")

        # Шаг 4: Поиск внутренних ссылок в меню
        print("[3/4] Сканирование меню личного кабинета...")
        main_soup = BeautifulSoup(r_post.text, 'html.parser')
        
        # Ищем все ссылки <a>
        links_to_download = set()
        for a_tag in main_soup.find_all('a', href=True):
            href = a_tag['href']
            # Превращаем относительные ссылки в абсолютные
            full_url = urljoin(r_post.url, href)
            parsed_url = urlparse(full_url)
            
            # Скачиваем только ссылки с того же домена lko.vrngmu.ru
            if parsed_url.netloc == "lko.vrngmu.ru":
                # Исключаем logout, восстановление пароля, регистрацию и т.д.
                path = parsed_url.path.lower()
                if any(x in path for x in ["logout", "login", "register", "forgot-password", "support"]):
                    continue
                # Исключаем ссылки на скачивание файлов (.pdf, .docx, .zip и т.д.)
                if any(path.endswith(ext) for ext in [".pdf", ".docx", ".xlsx", ".zip", ".rar", ".png", ".jpg"]):
                    continue
                    
                links_to_download.add(full_url)

        print(f"Найдено {len(links_to_download)} уникальных разделов для скачивания.")

        # Шаг 4: Скачивание найденных страниц
        print("[4/4] Скачивание страниц разделов...")
        for url in links_to_download:
            parsed_url = urlparse(url)
            # Формируем имя файла из пути URL
            filename = parsed_url.path.strip("/").replace("/", "_")
            if not filename:
                filename = "dashboard"
            filename += ".html"
            
            file_path = os.path.join(output_dir, filename)
            
            print(f"Скачивание {url} -> {file_path} ...", end="", flush=True)
            try:
                r_page = session.get(url)
                if r_page.status_code == 200:
                    with open(file_path, "w", encoding="utf-8") as f:
                        f.write(r_page.text)
                    print(" Успешно")
                else:
                    print(f" Ошибка (статус {r_page.status_code})")
            except Exception as e:
                print(f" Ошибка подключения: {e}")

        print("\n=== Готово! ===")
        print(f"Все страницы сохранены в папку: {os.path.abspath(output_dir)}")
        print("Проверьте файлы в этой папке. Найдите страницы с расписанием, оценками и уведомлениями,")
        print("и отправьте мне их содержимое или HTML-код, чтобы я мог написать парсер для Android-приложения.")

    except Exception as e:
        print(f"\nПроизошла критическая ошибка: {e}")

if __name__ == "__main__":
    main()
