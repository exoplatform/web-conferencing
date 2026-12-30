/*
 * Copyright (C) 2026 eXo Platform SAS.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */

// How long, from the click or the key press, the call may take to be ready
const CALL_TIMEOUT_MS = 10000;
// How long a window may take to show a blank page again
const BLANK_TIMEOUT_MS = 3000;
const BLANK_CHECK_MS = 50;
// How long before the end of the call's time the buttons already there are asked for
const NEARLY_OVER_MS = 500;
const BLOCKED_MESSAGE = 'Call window blocked';
// The latest call being prepared in each window, by window name: the card of a person may be drawn again meanwhile
const preparedCalls = new Map();

/**
 * Settles as the given promise does, or is rejected once the delay is over.
 *
 * @param {Promise} promise the promise to wait for
 * @param {Number} delay in milliseconds
 * @returns {Promise} the bounded promise
 */
export function withTimeout(promise, delay) {
  return new Promise((resolve, reject) => {
    const timer = window.setTimeout(() => reject(new Error('Timed out')), delay);
    Promise.resolve(promise).then(
      value => {
        window.clearTimeout(timer);
        resolve(value);
      },
      error => {
        window.clearTimeout(timer);
        reject(error);
      });
  });
}

/**
 * Says whether the call could not be started because the browser blocked its window.
 *
 * @param {Error} error the cause of the failure
 * @returns {Boolean} true for a blocked window
 */
export function isWindowBlocked(error) {
  return !!(error && error.message && error.message.indexOf(BLOCKED_MESSAGE) === 0);
}

/**
 * Starts a call from a click or a key press. The call window is opened at once, while the browser still allows it, says
 * that the call is being prepared, and gets its address once the call buttons of the connectors are loaded. A window
 * showing the page of the call, loading or in the call, or a page of another site, is only focused; any other window is
 * blanked, then the call is started in it. This includes the page of an ended call, or of one which failed to start and
 * hid its loader. While a call is being prepared in a window left open, and until its page shows once the connector has
 * started it, that window is only focused; once it is closed, the call is prepared again and the latest attempt alone
 * reports its failure.
 *
 * @param {Object} options the call to start
 * @param {String} options.windowName name of the call window, after a connector and its id of the call. Without a link,
 *          the call is started by the button of that connector when it is there
 * @param {String} options.callId id of the call
 * @param {Object} options.preparing what the window says until then: its message, and personName, a function returning a
 *          promise of the name of the person called
 * @param {Function} options.loadCallButtons returns a promise of the call buttons, those of links first; it is given a
 *          promise resolved when the time to start the call is nearly over
 * @param {Function} options.onFailure called when the call is known not to start
 * @returns {Promise} resolved once the call is requested or given up, the same one while that call is being prepared
 */
export function launchCall({windowName, callId, preparing, loadCallButtons, onFailure}) {
  const prepared = preparedCalls.get(windowName);
  if (prepared && !prepared.callWindow.closed && (!prepared.started || isBlankWindow(prepared.callWindow))) {
    prepared.callWindow.focus();
    return prepared.launch;
  }
  preparedCalls.delete(windowName);
  const callWindow = window.open('', windowName);
  if (!callWindow) {
    onFailure(new Error(BLOCKED_MESSAGE));
    return Promise.resolve();
  }
  const alreadyBlank = isBlankWindow(callWindow);
  if (alreadyBlank) {
    showPreparing(callWindow, preparing);
  } else {
    callWindow.focus();
    if (showsAnotherSite(callWindow) || showsOngoingCall(callWindow, callId)) {
      return Promise.resolve();
    }
  }
  const nearlyOver = new Promise(resolve => window.setTimeout(resolve, CALL_TIMEOUT_MS - NEARLY_OVER_MS));
  const call = {callWindow};
  preparedCalls.set(windowName, call);
  call.launch = withTimeout(loadCallButtons(nearlyOver), CALL_TIMEOUT_MS)
    .then(callButtons => !callWindow.closed
      // the window may have reached another site meanwhile
      && !showsAnotherSite(callWindow)
      && blankWindow(callWindow).then(() => {
        if (callWindow.closed) {
          return null;
        }
        // a connector gives the window its address only after its own requests
        if (!alreadyBlank) {
          showPreparing(callWindow, preparing);
        }
        return startIn(callWindow, callButtons, windowName);
      }).then(() => {
        call.started = true;
      }))
    .catch(error => {
      if (!callWindow.closed && isBlankWindow(callWindow)) {
        callWindow.close();
      }
      if (preparedCalls.get(windowName) === call) {
        onFailure(error);
      }
    })
    .finally(() => {
      // a started call is kept: its window stays blank until the connector gives it its address
      if (!call.started && preparedCalls.get(windowName) === call) {
        preparedCalls.delete(windowName);
      }
    });
  return call.launch;
}

// Writes into the blank call window that the call is being prepared, and for whom once the name is known. The elements
// are built here and get text only: nothing is requested, and no value is read as markup
function showPreparing(callWindow, preparing) {
  try {
    writePreparing(callWindow, preparing);
  } catch (e) {
    // the text is only information: the call starts without it
  }
}

function writePreparing(callWindow, {message, personName}) {
  const page = callWindow.document;
  page.title = message;
  page.documentElement.lang = document.documentElement.lang;
  page.documentElement.dir = document.documentElement.dir;
  // the browser's own colours, light or dark as the system is set
  page.documentElement.style.colorScheme = 'light dark';
  page.body.style.cssText = 'font-family: Helvetica, Arial, sans-serif; font-size: 20px; text-align: center; margin-top: 35vh';
  const status = page.createElement('div');
  status.setAttribute('role', 'status');
  const text = page.createElement('p');
  text.textContent = message;
  const name = page.createElement('p');
  status.appendChild(text);
  status.appendChild(name);
  page.body.textContent = '';
  page.body.appendChild(status);
  // the call starts without the name when it cannot be read
  personName().then(value => name.textContent = value || '', () => null);
}

function startIn(callWindow, callButtons, windowName) {
  const startable = callButtons
    .map(button => button.callSettings)
    .filter(settings => settings && (settings.urlConnector || settings.provider && settings.provider.startCall));
  // a link comes first; then the connector the window is named after, so that a later click finds the call in it
  const callSettings = startable.find(settings => settings.urlConnector)
    || startable.find(settings => `${settings.provider.getType()}-${settings.callId}` === windowName)
    || startable[0];
  if (!callSettings) {
    throw new Error('No call connector');
  }
  if (callSettings.urlConnector) {
    let url = callSettings.urlConnector;
    if (!url.match(/^(https?:\/\/|\/portal\/)/)) {
      url = `//${url}`;
    }
    callWindow.name = '';
    callWindow.opener = null;
    callWindow.location = url;
    return null;
  }
  // The connector opens the window by name: it takes the name the connector computes from the server's answer
  callWindow.name = `${callSettings.provider.getType()}-${callSettings.callId}`;
  return callSettings.provider.startCall(callSettings.context);
}

// Whether the window shows a page of another site, which cannot be read: a connector may hold its calls there, so one may
// be running in it. The browser's own error page cannot be read either, and is not told apart
function showsAnotherSite(callWindow) {
  try {
    return !callWindow.location.href;
  } catch (e) {
    return true;
  }
}

// Whether the window shows the page of the call, loading or running: the address ends with the call id, and the page of
// jitsi-call (templates/call.html) is neither over nor failed. call.js (initExitScreen) fills the empty #exit-screen
// when the call has ended and the window could not close itself. It hides #loader once the frame of Jitsi, added as
// soon as the call is joined, has loaded: a hidden loader without a frame is a call which failed to start, unless the
// sign-in screen is shown in #signin-popup
function showsOngoingCall(callWindow, callId) {
  try {
    const lastSegment = decodeURIComponent(callWindow.location.pathname.split('/').pop());
    if (lastSegment.toLowerCase() !== callId.toLowerCase()) {
      return false;
    }
    const page = callWindow.document;
    if (page.readyState !== 'complete') {
      return true;
    }
    const exitScreen = page.getElementById('exit-screen');
    const loader = page.getElementById('loader');
    const signIn = page.getElementById('signin-popup');
    const failed = !!loader && loader.style.display === 'none' && !page.querySelector('iframe')
      && !(signIn && signIn.children.length);
    return !!exitScreen && !exitScreen.children.length && !failed;
  } catch (e) {
    // An address which cannot be decoded is not the one of a call
    return false;
  }
}

// A connector navigates the window only to an address other than the one it shows
function blankWindow(callWindow) {
  if (isBlankWindow(callWindow)) {
    return Promise.resolve();
  }
  callWindow.location.replace('about:blank');
  let timer;
  const blank = new Promise(resolve => {
    timer = window.setInterval(() => (callWindow.closed || isBlankWindow(callWindow)) && resolve(), BLANK_CHECK_MS);
  });
  return withTimeout(blank, BLANK_TIMEOUT_MS).finally(() => window.clearInterval(timer));
}

function isBlankWindow(callWindow) {
  try {
    return callWindow.location.href === 'about:blank';
  } catch (e) {
    // A window on another origin is not blank
    return false;
  }
}
