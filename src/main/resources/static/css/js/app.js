document.addEventListener('DOMContentLoaded', function () {

    // 1. pop-up notifications: success fades after 4s, errors stay for 9s
    if (window.bootstrap) {
        document.querySelectorAll('.app-toasts .toast').forEach(function (el) {
            var delay = el.classList.contains('text-bg-danger') ? 9000 : 4000;
            new bootstrap.Toast(el, { delay: delay }).show();
        });
    }

    // 2. search box and filter chips
    document.querySelectorAll('[data-filter-scope]').forEach(function (scope) {
        var search = scope.querySelector('[data-filter-search]');
        var chips = scope.querySelectorAll('[data-filter-chip]');
        var items = scope.querySelectorAll('[data-filter-item]');
        var empty = scope.querySelector('[data-filter-empty]');
        var status = 'ALL';

        function apply() {
            var q = search ? search.value.trim().toLowerCase() : '';
            var shown = 0;
            items.forEach(function (item) {
                var text = (item.getAttribute('data-text') || '').toLowerCase();
                var tokens = (item.getAttribute('data-status') || '').split(' ');
                var okStatus = status === 'ALL' || tokens.indexOf(status) >= 0;
                var okText = q === '' || text.indexOf(q) >= 0;
                var visible = okStatus && okText;
                item.classList.toggle('d-none', !visible);
                if (visible) { shown++; }
            });
            if (empty) { empty.classList.toggle('d-none', shown > 0 || items.length === 0); }
        }

        if (search) { search.addEventListener('input', apply); }
        chips.forEach(function (chip) {
            chip.addEventListener('click', function () {
                chips.forEach(function (c) { c.classList.remove('active'); });
                chip.classList.add('active');
                status = chip.getAttribute('data-filter-chip');
                apply();
            });
        });
        apply();
    });

    // 3. the payment pop-up on the Rent page is filled from the card whose button was tapped
    var payModal = document.getElementById('payModal');
    if (payModal) {
        payModal.addEventListener('show.bs.modal', function (event) {
            var button = event.relatedTarget;
            var card = button ? button.closest('[data-filter-item]') : null;
            if (!card) { return; }

            var pending = card.querySelector('input[name=amount]').value;
            payModal.querySelector('input[name=dueId]').value = card.querySelector('input[name=dueId]').value;
            payModal.querySelector('[data-pay-name]').textContent = card.querySelector('.js-name').textContent.trim();
            payModal.querySelector('[data-pay-pending]').textContent = card.querySelector('.js-pending').textContent.trim();

            var amount = payModal.querySelector('input[name=amount]');
            amount.value = pending;
            amount.max = pending;
        });
    }

    // 4. put the cursor in the first field when a pop-up opens
    document.querySelectorAll('.modal').forEach(function (modal) {
        modal.addEventListener('shown.bs.modal', function () {
            var field = modal.querySelector('input:not([type=hidden]):not([disabled]), select');
            if (field) { field.focus(); }
        });
    });
});

// 5. ask before risky actions, and lock the buttons after the first tap so nothing is sent twice
//    - <form data-confirm="Are you sure?">            fixed message
//    - <form data-confirm-pay> inside a rent card      message built from the card
document.addEventListener('submit', function (event) {
    var form = event.target;
    var message = form.getAttribute ? form.getAttribute('data-confirm') : null;

    if (!message && form.hasAttribute && form.hasAttribute('data-confirm-pay')) {
        var card = form.closest('[data-filter-item]');
        if (card) {
            var name = card.querySelector('.js-name').textContent.trim();
            var pending = card.querySelector('.js-pending').textContent.trim();
            message = 'Record ' + pending + ' received from ' + name + '?';
        }
    }

    if (message && !window.confirm(message)) {
        event.preventDefault();
        return;
    }

    setTimeout(function () {
        form.querySelectorAll('button[type=submit], button:not([type])').forEach(function (b) {
            b.disabled = true;
        });
    }, 50);
});

// buttons come back to life if the browser restores the page with the Back button
window.addEventListener('pageshow', function (event) {
    if (event.persisted) {
        document.querySelectorAll('form button').forEach(function (b) { b.disabled = false; });
    }
});