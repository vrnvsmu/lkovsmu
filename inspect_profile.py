from bs4 import BeautifulSoup

with open('lko_pages/user_profile.html', 'r', encoding='utf-8') as f:
    soup = BeautifulSoup(f.read(), 'html.parser')

for div in soup.find_all('div'):
    title = div.find('div', class_=lambda c: c and 'text-gray-600' in c)
    val = div.find('div', class_=lambda c: c and 'text-indigo-900' in c)
    if title and val:
        print(f"{title.get_text(strip=True)} -> {val.get_text(strip=True)}")
