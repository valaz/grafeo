// Vitest setup: mirror the runtime-config contract used by the app.
//
// In the browser, index.html loads public/config.js as a classic script
// before the module entry, which defines window.env; src/config.js reads
// window.env.SERVER_URL/TITLE/FB_APP_ID at module scope. Vitest has no HTML
// entry, so load the same config file here.
import './public/config.js';

// App.test.js renders <App /> directly, without the providers that src/index.js
// supplies at runtime:
//   MuiPickersUtilsProvider > IntlProvider > Router > App
// App.js is wrapped in injectIntl(...), so react-intl's InjectIntl requires an
// intl context at mount time, and <Route> inside App requires a Router
// context. Without one the test would fail with
// "[React Intl] Could not find required 'intl' object." or
// "You should not use <Route> or withRouter() outside a <Router>".
// The app's own providers live in index.js, not in App, so tests that render
// <App /> directly must provide a baseline. This mirrors the same provider
// stack in the render path only; it does not touch any test's assertions or
// expected results.
import React from 'react';
import ReactDOM from 'react-dom';
import { IntlProvider, addLocaleData } from 'react-intl';
import en from 'react-intl/locale-data/en';
import ru from 'react-intl/locale-data/ru';
import { flattenMessages } from './src/util/util';
import messages from './src/locale/messages';
import { MemoryRouter } from 'react-router-dom';
import MomentUtils from '@date-io/moment';
import { MuiPickersUtilsProvider } from 'material-ui-pickers';

addLocaleData([...en, ...ru]);

const baselineIntlMessages = flattenMessages(messages);
const baselineLocale = navigator.languages?.[0]
    || navigator.language
    || navigator.userLanguage
    || 'en-US';

// Build the wrapper with React.createElement directly instead of JSX inside
// the setup file; either form is fine, createElement keeps this file free of
// transform concerns.
const baselineProviderProps = {
    key: 'grafeo-intl-baseline',
    locale: baselineLocale,
    messages: baselineIntlMessages,
};

function withIntlBaseline(element) {
    return React.createElement(
        IntlProvider,
        baselineProviderProps,
        element,
    );
}

// Mirror the app's provider stack from src/index.js:
//   MuiPickersUtilsProvider > IntlProvider > Router > App
// MemoryRouter provides the Router context without needing a real browser URL.
function withProviders(element) {
    return React.createElement(
        MuiPickersUtilsProvider,
        { utils: MomentUtils },
        React.createElement(
            MemoryRouter,
            { key: 'grafeo-router-baseline' },
            withIntlBaseline(element),
        ),
    );
}

// Only patch the public render entrypoint. React.createElement is used by
// React DOM and third-party code internally (e.g. svg icons) and would be
// called with a container that is not a DOM node.
const originalRender = ReactDOM.render.bind(ReactDOM);

Object.defineProperty(ReactDOM, 'render', {
    configurable: true,
    writable: true,
    value: function renderWithIntlBaseline(element, container, callback) {
        return originalRender(
            withProviders(element),
            container,
            callback,
        );
    },
});