Vue.config.devtools = true;

import CallButtons from './components/CallButtons.vue';
import CardCallButton from './components/CardCallButton.vue';
import {withTimeout} from './CallLauncher.js';
Vue.use(Vuetify);
const vuetify = new Vuetify(eXo.env.portal.vuetifyPreset);

// getting language of user
const lang = (eXo && eXo.env && eXo.env.portal && eXo.env.portal.language) || 'en';
const localePortlet = 'locale.webconferencing';
const resourceBundleName = 'WebConferencingClient';
const url = `${eXo.env.portal.context}/${eXo.env.portal.rest}/i18n/bundle/${localePortlet}.${resourceBundleName}-${lang}.json`;
const log = webConferencing.getLog('webconferencing');

const CARD_SEARCH_TIMEOUT_MS = 10000;
// How long the hidden build of a card's call buttons may take before it is given up
const CARD_BUILD_TIMEOUT_MS = 20000;
const CARD_PENDING_CLASS = 'call-button-card--pending';
let cardConnector;

export function create(context, target, typeClass, params, onMount) {
  const result = new Promise((resolve, reject) => {
    if (target) {
      const mountEl = document.createElement('div'); // div for vue mounting
      // we need the target as the parent container to use that classes for call button settings
      target.appendChild(mountEl);

      exoi18n.loadLanguageAsync(lang, url).then((i18n) => {
        const comp = new Vue({
          el: mountEl,
          components: {
            CallButtons
          },
          data() {
            return {
              language: lang,
              resourceBundleName,
              callContext: {}
            };
          },
          mounted() {
            this.setCallContext(context);
          },
          methods: {
            setCallContext(context) {
              Vue.set(this, 'callContext', context);
            }
          },
          i18n,
          vuetify,
          render: function(h) {
            return h(CallButtons, {
              props: {
                language: lang,
                resourceBundleName,
                callContext: this.callContext,
                params: params,
              },
              on: {
                created: function(callButtons) {
                  resolve({
                    vm: comp,
                    getCallButtons: () => callButtons,
                    update: function(context) {
                      const targetId = context.isUser ? context.userId : context.isSpace ? context.spaceId : context.isRoom ? context.roomName : null;
                      if (targetId) {
                        log.trace(`>> update target: ${  targetId}`);
                      } else {
                        log.trace(`>> update >> cannot find target from context: ${  JSON.stringify(context)}`);
                      }
                      comp.setCallContext(context);
                    },
                    getElement: function() {
                      return this.vm.$el;
                    }
                  });
                }
              }
            });
          }
        });
        if (onMount) {
          onMount(comp);
        }
      }).finally(() => {
        Vue.prototype.$utils.includeExtensions('VisioConnector');
      });
    } else {
      const log = webConferencing.getLog('webconferencing');
      log.error('Error getting the extension container');
      reject(new Error('Error getting the extension container'));
    }
  });

  return result;
}

/**
 * The call button of a user card: a plain button, which needs no request about the person. The call buttons of the
 * connectors are built when it is hovered, focused or used, then take its place. Without a connector able to start a
 * call from this button, the call buttons are built at once.
 *
 * @param {Object} context the call context of the person
 * @param {HTMLElement} target the container of the button
 * @param {String} typeClass the style class of the call button
 * @param {Object} params the parameters of the call button
 * @returns {Promise} resolved once the button is drawn
 */
export function createForCard(context, target, typeClass, params) {
  memoizeDetails(context);
  return Promise.all([exoi18n.loadLanguageAsync(lang, url), findCardConnector()])
    .then(([i18n, connector]) => connector
      && getCallId(connector, context).then(callId => mountCardButton({
        context, target, typeClass, params, i18n, callId, windowName: `${connector.getType()}-${callId}`,
      }))
      || create(context, target, typeClass, params));
}

// One answer about the person serves every connector and the start of the call
function memoizeDetails(context) {
  const details = context.details;
  let answer;
  context.forgetDetails = () => answer = null;
  context.details = () => {
    if (!answer) {
      answer = details.call(context);
      answer.then(null, context.forgetDetails);
    }
    return answer;
  };
}

// A connector able to start a call, the first to load among the active ones. The answer serves the whole page, but a
// search which ran out of time starts over at the next card
function findCardConnector() {
  if (!cardConnector) {
    Vue.prototype.$utils.includeExtensions('VisioConnector');
    const search = new Promise((resolve, reject) => {
      webConferencing.getProvidersConfig().then(configs => {
        const connectors = configs.map(config => new Promise(done => {
          webConferencing.getProvider(config.type).then(provider => {
            if (provider.isInitialized && provider.startCall && provider.getCallId) {
              resolve(provider);
            }
            done();
          }, () => done());
        }));
        Promise.all(connectors).then(() => resolve(null));
      }, reject);
    });
    cardConnector = withTimeout(search, CARD_SEARCH_TIMEOUT_MS).catch(error => {
      cardConnector = null;
      log.warn('No call connector found for the user cards', error);
      return null;
    });
  }
  return cardConnector;
}

// A call with one person is named after the two usernames: no request is needed
function getCallId(connector, context) {
  const localContext = Object.assign({}, context, {details: () => Promise.resolve({id: context.userId})});
  return new Promise((resolve, reject) => connector.getCallId(localContext).then(resolve, reject));
}

function mountCardButton({context, target, typeClass, params, i18n, callId, windowName}) {
  let realButton;
  let startNow = () => null;
  const mountEl = document.createElement('div');
  let comp = null;
  const loadRealButton = nearlyOver => {
    if (!realButton) {
      realButton = buildHiddenButton(context, target, typeClass, params, listener => startNow = listener).catch(error => {
        realButton = null;
        log.warn('Call buttons of a user card not loaded', error);
        throw error;
      });
    }
    if (nearlyOver) {
      nearlyOver.then(() => startNow());
    }
    return realButton;
  };
  const showRealButton = (button, hadFocus) => {
    comp.$destroy();
    comp.$el.remove();
    target.classList.remove(CARD_PENDING_CLASS);
    if (hadFocus) {
      const control = button.getElement().querySelector('button, a[href], [tabindex="0"]');
      if (control) {
        control.focus();
      }
    }
  };
  target.appendChild(mountEl);
  comp = new Vue({
    el: mountEl,
    i18n,
    vuetify,
    render: h => h(CardCallButton, {
      props: {
        windowName,
        callId,
        // the answer about the person, which the call needs anyway
        personName: () => Promise.resolve(context.details()).then(person => person.title),
        loadRealButton,
        showRealButton,
      },
    }),
  });
}

function buildHiddenButton(context, target, typeClass, params, onStartNow) {
  target.classList.add(CARD_PENDING_CLASS);
  let component;
  const built = create(context, target, typeClass, Object.assign({}, params, {behindCardButton: onStartNow}),
    mounted => component = mounted);
  return withTimeout(built, CARD_BUILD_TIMEOUT_MS)
    .then(button => {
      if (!button.getCallButtons().length) {
        throw new Error('No call button');
      }
      return button;
    })
    .catch(error => {
      // a build given up is removed, and the next one asks about the person again
      if (component) {
        component.$destroy();
        component.$el.remove();
      }
      context.forgetDetails();
      throw error;
    });
}
