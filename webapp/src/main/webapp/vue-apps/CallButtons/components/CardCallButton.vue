<!--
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
-->
<template>
  <!-- no tooltip without a pointer that hovers: content appearing on a tap can make the browser hold back its click -->
  <v-tooltip :disabled="!canHover" bottom>
    <template #activator="{ on }">
      <v-btn
        ref="button"
        :aria-label="$t('webconferencing.callHeader')"
        class="cardCallButton"
        icon
        v-on="on"
        @mouseenter.native="prepare"
        @focus.native="prepare"
        @pointerdown.native="holdPointer"
        @keydown.native="holdKey"
        @keyup.native="releaseKey"
        @blur.native="releaseKey"
        @click.stop.prevent="start">
        <v-icon size="20">fas fa-video</v-icon>
      </v-btn>
    </template>
    <span>{{ $t('webconferencing.callHeader') }}</span>
  </v-tooltip>
</template>

<script>
import {launchCall, isWindowBlocked} from '../CallLauncher.js';

// After a finger lifts, how long its click is waited for: the browser may send it in a later task
const TOUCH_CLICK_WAIT_MS = 350;

export default {
  props: {
    windowName: {
      type: String,
      required: true
    },
    callId: {
      type: String,
      required: true
    },
    personName: {
      type: Function,
      required: true
    },
    loadRealButton: {
      type: Function,
      required: true
    },
    showRealButton: {
      type: Function,
      required: true
    },
  },
  data: () => ({
    canHover: !window.matchMedia || !window.matchMedia('(hover: none)').matches,
    realButton: null,
    pending: false,
    pointerDown: false,
    keyDown: false,
  }),
  beforeDestroy() {
    this.removePointerListeners();
    window.clearTimeout(this.clickWait);
  },
  methods: {
    prepare() {
      return this.loadRealButton().then(button => {
        this.realButton = button;
        this.swapLater();
        return button;
      }).catch(() => null); // the click reports the failure
    },
    start() {
      this.pending = true;
      const launch = this.launch = launchCall({
        windowName: this.windowName,
        callId: this.callId,
        preparing: {message: this.$t('webconferencing.preparingCall'), personName: this.personName},
        loadCallButtons: nearlyOver => {
          const load = () => this.loadRealButton(nearlyOver);
          let tapOver = false;
          nearlyOver.then(() => tapOver = true);
          // a build which reaches its own time limit while the tap still waits for it is made again, once
          return load().catch(error => {
            if (error.message === 'Timed out' && !tapOver) {
              return load();
            }
            throw error;
          }).then(button => {
            this.realButton = button;
            this.swapLater();
            return button.getCallButtons();
          });
        },
        onFailure: this.showFailure,
      });
      launch.finally(() => {
        // a closed window tapped again starts another launch
        if (launch === this.launch) {
          this.pending = false;
          this.swapLater();
        }
      });
      this.releasePointer();
    },
    holdPointer(event) {
      this.removePointerListeners();
      window.clearTimeout(this.clickWait);
      this.pointerDown = true;
      const mouse = event.pointerType === 'mouse';
      this.pointerRelease = release => {
        this.removePointerListeners();
        if (mouse || release.type === 'pointercancel') {
          this.releasePointer();
        } else {
          this.clickWait = window.setTimeout(() => this.releasePointer(), TOUCH_CLICK_WAIT_MS);
        }
      };
      window.addEventListener('pointerup', this.pointerRelease, true);
      window.addEventListener('pointercancel', this.pointerRelease, true);
    },
    releasePointer() {
      window.clearTimeout(this.clickWait);
      if (this.pointerDown) {
        this.pointerDown = false;
        this.swapLater();
      }
    },
    removePointerListeners() {
      if (this.pointerRelease) {
        window.removeEventListener('pointerup', this.pointerRelease, true);
        window.removeEventListener('pointercancel', this.pointerRelease, true);
        this.pointerRelease = null;
      }
    },
    holdKey(event) {
      if (event.key === 'Enter' || event.key === ' ') {
        if (event.repeat) {
          // a key held down acts once
          event.preventDefault();
        } else {
          this.keyDown = true;
        }
      }
    },
    releaseKey() {
      if (this.keyDown) {
        this.keyDown = false;
        this.swapLater();
      }
    },
    // Run in a next task: a mouse or a key dispatches its click before it, a touch one is waited for by releasePointer
    swapLater() {
      window.setTimeout(() => this.swap(), 0);
    },
    // Replacing the button under a pointer or a key held down would lose the click
    swap() {
      if (this.realButton && !this.pending && !this.pointerDown && !this.keyDown && !this._isDestroyed) {
        this.showRealButton(this.realButton, document.activeElement === this.$refs.button.$el);
      }
    },
    showFailure(error) {
      document.dispatchEvent(new CustomEvent('alert-message', {detail: {
        alertMessage: this.$t(isWindowBlocked(error) ? 'webconferencing.callBlocked' : 'webconferencing.callUnavailable'),
        alertType: 'error',
      }}));
    },
  },
};
</script>
