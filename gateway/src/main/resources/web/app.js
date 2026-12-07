const output = document.querySelector('#output');
function element(tag, text) {
    const node = document.createElement(tag);
    node.textContent = text;
    return node;
}
function showReport(report) {
    const s = report.submission;
    const card = element('article', '');
    card.className = report.success ? 'passed' : 'failed';
    card.append(element('h3', s.student + ' · ' + (report.success ? 'Проверка пройдена' : 'Проверка не пройдена')),
        element('small', s.assignment + ' · ' + new Date(s.submittedAt).toLocaleString('ru') + ' · ' + s.id));
    const list = element('ul', '');
    report.checks.forEach(c => list.append(element('li', (c.passed ? '✓ ' : '✗ ') + c.name + ' — ' + c.detail)));
    const link = element('a', 'Скачать исходный архив');
    link.href = '/artifacts/' + encodeURIComponent(s.id);
    link.download = s.id + '.zip';
    card.append(list, link);
    output.append(card);
}
async function request(url, options) {
    const response = await fetch(url, options);
    const data = await response.json();
    if (!response.ok) throw Object.assign(new Error(data.error), {retry: data.retry});
    return data;
}
async function run(button, action) {
    button.disabled = true;
    output.textContent = 'Идёт запрос…';
    try {
        const data = await action();
        output.replaceChildren();
        if (Array.isArray(data.reports)) {
            output.append(element('p', 'Сдач: ' + data.total + ' · Успешно: ' + data.passed + ' · Не прошли: ' + data.failed));
            data.reports.forEach(showReport);
            data.pending.forEach(s => {
                const card = element('article', s.student + ' · Ожидает анализа');
                const retry = element('button', 'Повторить анализ');
                retry.onclick = () => run(retry, () => request('/submissions/' + s.id + '/retry', {method: 'POST'}));
                card.append(retry);
                output.append(card);
            });
        } else showReport(data);
    } catch (e) {
        output.textContent = e.message || 'Ошибка соединения';
        if (e.retry) {
            const retry = element('button', 'Повторить анализ сохранённой сдачи');
            retry.onclick = () => run(retry, () => request(e.retry, {method: 'POST'}));
            output.append(retry);
        }
    } finally { button.disabled = false; }
}
document.querySelector('#upload').onsubmit = event => {
    event.preventDefault();
    const form = event.target;
    const data = new FormData(form);
    const query = new URLSearchParams({student: data.get('student'), assignment: data.get('assignment')});
    run(form.querySelector('button'), () => request('/submissions?' + query,
        {method: 'POST', headers: {'Content-Type': 'application/zip'}, body: data.get('file')}));
};
document.querySelector('#lookup').onsubmit = event => {
    event.preventDefault();
    const form = event.target;
    run(form.querySelector('button'), () => request('/assignments/' + encodeURIComponent(form.elements.assignment.value) + '/reports'));
};
