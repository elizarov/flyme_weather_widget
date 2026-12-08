# Сторонние материалы

`docs/dash-weather/ic_weather_*.png` — оригинальные изображения приборного
экрана из прошивки DHU1. Исходные PNG сохранены без изменений; соседние SVG
содержат эти же PNG на тёмной подложке для документации.
Контрольные суммы изображений приведены в
[`docs/dash-weather/manifest.json`](docs/dash-weather/manifest.json).
Права на штатные изображения принадлежат их правообладателям; лицензия
Apache 2.0 проекта на эти материалы не распространяется. Они используются
только в документации и не включаются в APK виджета.

Локальный расчёт восхода и заката использует опубликованные NOAA уравнения
солнечного положения (Jean Meeus), зенит 90,833° и уточнение времени события.
Новая реализация на Java не включает стороннюю библиотеку.
[Описание расчёта](https://gml.noaa.gov/grad/solcalc/calcdetails.html) ·
[Эталонный калькулятор](https://gml.noaa.gov/grad/solcalc/)

`widget/src/main/res/drawable-nodpi/yandex_*.png` — оригинальные погодные иконки
Яндекс Погоды. Их превью в `docs/widget-weather/*.svg` содержат те же исходные
PNG на подложке для документации. Права принадлежат Яндексу; лицензия Apache 2.0 проекта
на эти материалы не распространяется. Источник прогноза указывается отдельной подписью в интерфейсе.

Официальный источник: https://disk.yandex.ru/d/RMjLetZ7DVq2jg

Правила оформления: https://probki.s3.yandex.net/Guide_weather_full.pdf

Исходные PNG сохранены без изменения цветов, рисунка и пропорций. Приложение
выбирает контрастные светлые/тёмные варианты. Один набор иконок используется для всех источников прогноза.

Данные [Open-Meteo](https://open-meteo.com/) предоставляются по [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Виджет округляет температуру до целых градусов и отображает код погоды ВМО иконкой.

Координаты отдельных метеостанций запрашиваются в реестре ВМО OSCAR/Surface
и хранятся локально в SQLite. [OSCAR/Surface](https://oscar.wmo.int/surface/)


`widget/src/main/res/drawable/ic_github.xml` — GitHub Mark из Primer Octicons,
перенесённый из SVG в Android VectorDrawable без изменения контура.
Источник: https://github.com/primer/octicons/blob/main/icons/mark-github-16.svg
Лицензия: MIT, https://github.com/primer/octicons/blob/main/LICENSE

Copyright (c) 2026 GitHub Inc.

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in
all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
THE SOFTWARE.
