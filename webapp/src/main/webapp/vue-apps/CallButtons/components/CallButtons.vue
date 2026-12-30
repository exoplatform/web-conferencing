<template>
  <v-app class="VuetifyApp ma-0">
    <div
      ref="callbutton"
      v-show="providersButton.length"
      :class="['call-button-container']">
      <component
        :is="isMenu ? 'menuItems' : 'dropdown'"
        v-if="!isSingleBtn"
        ref="dropdown"
        v-click-outside="hideDropdown"
        :positionclass="positionClass"
        :providersbutton="providersButton"
        :isopen="isOpen"
        :header="header"
        @updated="createButtons"
        @getRefs="getRef($event)"
        @showDropdown="showDropdown($event)"
        @dropdownIsVisualized="fireDropdownIsVisualized"
        @selectedProvider="hideDropdown" />
      <singlebtn
        v-else
        ref="singlebtn"
        :is-menu="isMenu" />
    </div>
  </v-app>
</template>

<script>
import Dropdown from './Dropdown.vue';
import menuItems from './MenuItems.vue';
import singlebtn from './SingleButton.vue';

export default {
  name: 'CallButtons',
  components: {
    Dropdown,
    singlebtn,
    menuItems
  },
  directives: {
    'click-outside': {
      priority: 700,
      bind: function(el, binding, vnode) {
        if (el.classList.value.includes('dropdown-vue')) { // TODO too general text 'dropdown-vue' to detect exactky our dropdown
          el.clickOutside = function(e) {
            if (!(el === e.target || el.contains(e.target))) {
              vnode.context[binding.expression](e);
            }
          };
          document.body.addEventListener('click', el.clickOutside);
        }
      },
      unbind: function(el) {
        if (el) {
          document.body.removeEventListener('click', el.clickOutside);
        }
      }
    }
  },
  props: {
    language: {
      type: String,
      required: true
    },
    resourceBundleName: {
      type: String,
      required: true
    },
    callContext: {
      type: Object,
      required: true
    },
    params: {
      type: Object,
      required: false
    }
  },
  data() {
    return {
      providersButton: [],
      error: null,
      isOpen: false,
      isDropdownVisualized: false, // is added to DOM
      childRef: null,
      isFirstInitialization: true,
      log: null
    };
  },
  computed: {
    isSingleBtn: function() {
      return !(this.providersButton.length > 1 && this.shouldDisplayDropdown);
    },
    dropdown: function() {
      return this.$refs.callbutton.getBoundingClientRect();
    },
    dropdownContainer: function() {
      return this.$refs.dropdown.$refs.buttonsContainer.getBoundingClientRect();
    },
    client: function() {
      return document.body.getBoundingClientRect();
    },
    positionClass: function() {
      let position = 'right';
      if (this.isDropdownVisualized) {
        const widthRelation =
          (this.client.width - this.dropdown.left) /
          this.dropdownContainer.width;
        if (widthRelation < 1.1) {
          position = 'left';
        }
      }
      return position;
    },
    parentContainerElement() {
      return this.$refs.callbutton.parentElement.parentElement.parentElement;
    },
    parentClass() {
      return Object.values(this.parentContainerElement.classList).join('');
    },
    condition() {
      return (
        this.parentClass.includes('call-button-mini') ||
        this.parentClass.includes('call-button--tiptip')
      );
    },
    shouldDisplayDropdown() {
      return !this.$refs.callbutton.closest('#peopleCompactCardBottomDrawer');
    },
    header() {
      return this.condition
        ? {
          bgHover: 'var(--allPagesBaseBackground, white)',
          // paddingClass: "pa-1",
          bgMini: this.isOpen ? 'var(--allPagesBorderColorDark, #d3d6db)' : 'var(--allPagesBaseBackground, #ffffff)'
        }
        : {
          bgHover: this.isOpen ? 'var(--allPagesGreyColor, #e1e8ee)' : 'var(--allPagesBaseBackground, white)'
          // paddingClass: "px-2"
        };
    },
    isMenu() {
      return this.params && this.params.isMenu;
    },
  },
  watch: {
    callContext() {
      this.setProvidersButtons(this.callContext);
    }
    // screenWidth(newWidth, oldWidth) {
    //   if (newWidth <= 980) {
    //     console.log("WIIDTH")
    //     // this.parentClass = this.parentClass + "call-button-mini";
    //   }
    // }
  },
  created() {
    this.log = webConferencing.getLog('webconferencing');
  },
  // mounted() {
  //   this.$nextTick(() => {
  //     window.addEventListener("resize", this.onResize);
  //   });
  // },
  methods: {
    // onResize() {
    //   this.screenWidth = window.innerWidth;
    // },
    setProvidersButtons(context) {
      this.providersButton.splice(0);
      this.$refs.callbutton.classList.remove('single');
      this.hideDropdown();
      const thevue = this;
      try {
        if (context && context.details && this.providersButton.length === 0) {
          const callButtons = [];
          context.parentClasses = this.parentClass;
          const id = context.isSpace ? context.spaceId : context.isUser ? context.userId : context.roomId;
          const ofUser = !context.isSpace && context.isUser;
          webConferencing.getAllProviders(id, false, ofUser).then(providers => {
            return Promise.all(providers.map(provider => {
              if (provider.isInitialized && provider.configured) {
                // A connector which rejects gives no button, the others keep theirs
                return new Promise(resolve => resolve(provider.callButton(context)))
                  .then(components => callButtons.push(...components))
                  .catch(err => {
                    // A connector rejects with a text when it has no error to report, or once it has logged it
                    const level = typeof err === 'string' ? 'debug' : 'error';
                    this.log[level](`No call button from ${provider.getTitle()}`, err);
                  });
              }
            })).then(() => {
              // Tri en fonction de la valeur de l'attribut "urlConnector"
              const rank = ({callSettings}) => Number(Boolean(callSettings && callSettings.urlConnector));
              callButtons.sort((a, b) => rank(b) - rank(a));
              return Promise.allSettled(callButtons).then(resCallButtons => {
                resCallButtons.forEach(button => {
                  if (button.status === 'fulfilled') {
                    this.providersButton.push(button.value);
                    if (button.value.$data) {
                      button.value.$data.header = 'CALL';
                    }
                  }
                });
                thevue.createButtons();
              });
            });
            
          }).catch(err => {
            this.log.error('Error building call buttons', err);
            // The buttons which could not be created would fail again
            this.providersButton.splice(0);
            thevue.createButtons();
          });
        } else if (context && !context.details) {
          // mini chat - TODO whata a logic for mini chat with context w/o details??
          // TODO Why we need to init if no context or its details?
          // TODO copypasted code - why we need it here??
          if (this.isFirstInitialization) {
            this.isFirstInitialization = false;
            this.log.trace('<< setProvidersButtons() << Call buttons are initialized first time');
            this.fireCreated();
          }
        }
      } catch (err) {
        this.log.error('Error building call buttons', err);
      }
    },
    createButtons() {
      this.log.trace('>> createButtons()');
      let ref;
      let vm = null;
      if (this.providersButton.length !== 0) {
        for (const [index, pb] of this.providersButton.entries()) {
          if (!this.isSingleBtn) {
            //add buttons to dropdown component
            if (this.isOpen) {
              ref = this.childRef.callbutton[index];
              // add vue button
              if (pb instanceof Vue) {
                vm = pb.$mount(); // TODO why we need vm globaly?
                pb.$children[0].setSingleBtn(this.isSingleBtn);
                // vm.$el.innerHTML = "<span class='v-btn__content'><i class='uiIconSocPhone uiIconBlue'></i>Jitsi Call</span>";
                ref.appendChild(vm.$el);
              } else {
                // add button as DOM Element
                ref.appendChild(pb);
              }
            }
          } else {
            //add a single button
            const callButton = this.$refs.callbutton.childNodes[0];
            this.$refs.callbutton.classList.add('single');
            callButton.innerHTML = '';
            if (pb instanceof Vue) {
              // add vue button
              vm = pb.$mount(); // TODO why we need vm globaly?
              pb.$children[0].setSingleBtn(this.isSingleBtn);

              callButton.appendChild(vm.$el);
            } else {
              // add button as DOM Element
              callButton.appendChild(pb);
            }
            if (this.$refs.singlebtn) {
              this.$refs.singlebtn.hideProviderControls();
            }
            break;
          }
        }
      } else {
        const callButton = this.$refs.callbutton.childNodes[0];
        callButton.innerHTML = '';
      }

      if (this.isFirstInitialization) {
        this.isFirstInitialization = false;
        this.log.trace('<< createButtons() << Call buttons are initialized first time');
        this.fireCreated();
      }
    },
    showDropdown() {
      this.isOpen = !this.isOpen;
    },
    hideDropdown() {
      if (this.isOpen) {
        this.isOpen = false;
        this.isDropdownVisualized = false;
        this.parentContainerElement.blur();
      }
    },
    getRef(ref) {
      this.childRef = ref;
    },
    fireCreated() {
      this.$emit('created');
    },
    fireDropdownIsVisualized() {
      this.isDropdownVisualized = true;
    }
  }
};
</script>

<style lang="less">
@import "../../../skin/less/variables.less";
@import "../../../skin/less/mixins.less";
.VuetifyApp {
  .v-list-item.call-button:hover{
    background-color: var(--allPagesPrimaryBackground, #f0f0f0) !important;
  }
  .call-button-container {
    min-width: 64px;
    max-width: 240px;
    button {
      .v-btn__content {
        letter-spacing: normal;
        // padding: 0 10px;
      }
    }
    &.single {
      // width: @width - 14px;
      height: 36px;
      border-radius: 3px;
      .single-btn-container {
        height: inherit;
        a {
          display: flex;
          height: inherit;
        }
        button {
          [class^="uiIcon"] {
            &::before {
              vertical-align: super;
            }
            &:hover{
              background-color: unset;
            }
          }
        }
      }
      &:hover {
      
        a:hover {
          i {
            color: @primaryColor;
          }
          span {
            color: unset;
          }
        }
      }
    }
    a {
      color: var(--allPagesDarkGrey, #4d5466) !important;
      letter-spacing: normal;
    }
    a:hover,
    a:focus {
      color: white !important;
      i {
        color: white !important;
      }
    }
    [class^="call-button-container-"] {
      width: 100%;
    }
    cursor: pointer !important;
    min-height: 36px;
  }
  [class^="call-button-container-"]:hover,
  .room-actions-container {
    .call-button-container {
      a {
        [class^="uiIcon"] {
          &:before {
            color: unset;
            margin-right: 4px;
          }
        }
      }
    }
  }
  #peopleCompactCardBottomDrawer .call-button-container.single {
    border: 0;
    padding: 0;
  }
  #peopleCompactCardBottomDrawer .single-btn-container {
    font-size: 1rem;
  }
  #peopleCompactCardBottomDrawer .call-button {
    padding: 0 8px;
    > div {
      width: 100%;
    }
  }
}
.call-button-mini {
  .VuetifyApp {
    .call-button-container {
      min-width: unset;
      &:hover {
        .dropdown-header {
          background-color: transparent;
        }
      }
      min-height: 10px;
      .dropdown-vue {
        .buttons-container {
          position: absolute;
          &.left {
            right: -10px;
          }
        }
      }
      &.single {
        padding: 0;
        border: none;
        background-color: transparent !important;
        // &.single-btn-container {
        button {
          [class^="uiIcon"] {
            &::before {
              vertical-align: baseline;
            }
          }
        }
        // }
        &:hover {
          background-color: transparent;
          .single-btn-container {
            background-color: transparent;
          }
        }
      }
    }
    &:hover {
      background-color: unset;
      .dropdown-vue {
        background-color: unset;
        .dropdown-header {
          background-color: unset;
          .uiIconMiniArrowDown {
            background: var(--allPagesBorderColorDark, #d3d6db);
            border-radius: 50%;
          }
        }
      }
      &.single {
        border: none;
        width: inherit;
        .single-btn-container {
          width: inherit;
        }
      }
    }

    .buttons-container {
      top: 27px;
      right: -15px!important;
      z-index: 100;
    }
  }
}
.call-button-mini.call-button--tiptip {
  .VuetifyApp {
    .call-button-container {
      &.single {
        padding: 0;
        button {
          [class^="uiIcon"] {
            &::before {
              vertical-align: super;
            }
          }
        }
      }
      .dropdown-vue {
        position: relative;
        .buttons-container {
          &.left {
            right: -16px;
          }
        }
        .dropdown-header {
          position: relative;
          .dropdown-heading {
            .uiIconSocPhone {
              vertical-align: unset;
              &::before {
                content: "\e92b";
              }
            }
          }
          .uiIconMiniArrowDown {
            position: absolute;
            right: -16px;
            font-size: 8px !important;
            padding: 4px;
            bottom: 2px;
            border-radius: 50%;
            &::before {
              color: @primaryColor;
            }
          }
        }
      }
      .buttons-container {
        position: absolute;
        top: 28px;
        box-shadow: 1px 1px 10px rgba(0, 0, 0, 0.15);
        [class^="call-button-container-"] {
          text-align: left;
          a,
          a:hover,
          a:focus {
            color: var(--allPagesBaseColor, black);
          }
          a:hover {
            i,
            span {
              color: white;
            }
          }
          &:hover {
            i,
            span {
              color: white;
            }
          }
        }
      }
    }
  }
}
.call-button-mini.call-button--chat-drawer {
  margin-right: 6px;
}
.space-title-action-components {
  .call-button.call-button--space {
    .call-button-container {
      margin: 0 15px;
      &.single {
        height: unset;
        .single-btn-container {
          .v-btn {
            vertical-align: -webkit-baseline-middle;
          }
        }
      }
    }
  }
}

#identity-popover {
  .call-button-popover--profile {
    button {
      i {
        font-size:18px !important;
      }
    }
  }
}
</style>
