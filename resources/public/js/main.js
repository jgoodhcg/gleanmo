// PWA: Service Worker registration and install prompt
(function() {
  if ('serviceWorker' in navigator) {
    navigator.serviceWorker.register('/sw.js');
  }

  var deferredPrompt = null;

  window.addEventListener('beforeinstallprompt', function(e) {
    e.preventDefault();
    deferredPrompt = e;
    showInstallBanner('android');
  });

  window.__pwaPrompt = function() {
    if (deferredPrompt) {
      deferredPrompt.prompt();
      deferredPrompt.userChoice.then(function() {
        deferredPrompt = null;
        hideInstallBanner();
      });
    }
  };

  function isStandalone() {
    return window.matchMedia('(display-mode: standalone)').matches ||
           window.navigator.standalone === true;
  }

  function isDismissed() {
    var ts = localStorage.getItem('pwa-dismiss');
    if (!ts) return false;
    var thirtyDays = 30 * 24 * 60 * 60 * 1000;
    return (Date.now() - parseInt(ts, 10)) < thirtyDays;
  }

  function showInstallBanner(platform) {
    if (isStandalone() || isDismissed()) return;
    var banner = document.getElementById('pwa-install-banner');
    if (!banner) return;
    banner.classList.remove('hidden');
    var androidEl = banner.querySelector('[data-pwa-android]');
    var iosEl = banner.querySelector('[data-pwa-ios]');
    if (androidEl) androidEl.classList.toggle('hidden', platform !== 'android');
    if (iosEl) iosEl.classList.toggle('hidden', platform !== 'ios');
  }

  function hideInstallBanner() {
    var banner = document.getElementById('pwa-install-banner');
    if (banner) banner.classList.add('hidden');
  }

  window.__pwaDismiss = function() {
    localStorage.setItem('pwa-dismiss', Date.now().toString());
    hideInstallBanner();
  };

  // On iOS Safari, no beforeinstallprompt fires — show iOS instructions
  document.addEventListener('DOMContentLoaded', function() {
    if (isStandalone() || isDismissed()) return;
    var isIOS = /iPad|iPhone|iPod/.test(navigator.userAgent) && !window.MSStream;
    if (isIOS && !deferredPrompt) {
      showInstallBanner('ios');
    }
  });
})();

// Spacedash chart colors. ECharts draws on a canvas, which can't read CSS
// variables, so chart options name colors as tokens ('var(--sd-a3)') or as
// the legacy dark-theme hex values, and this resolves both against the
// current theme and palette before the chart renders (system.md, Component
// Overrides: ECharts — a3 series, a1 for the current period, --sd-sub axis
// text, --sd-row grid lines).
const SD_LEGACY_CHART_COLORS = {
  '#c9d1d9': '--sd-ink', '#e6edf3': '--sd-ink',
  '#8b949e': '--sd-sub', '#929da9': '--sd-sub', '#9aa4b2': '--sd-sub',
  '#6b7785': '--sd-sub', '#77818d': '--sd-sub', '#45515d': '--sd-sub',
  '#30363d': '--sd-row', '#21262d': '--sd-row', '#242b33': '--sd-row',
  '#161b22': '--sd-row', '#1e2430': '--sd-row',
  '#0d1117': '--sd-bg',
  '#ffd400': '--sd-a1', '#32cd32': '--sd-a1', '#39cf83': '--sd-a1',
  '#06b6d4': '--sd-a3', '#22d3ee': '--sd-a3', '#3b82f6': '--sd-a3',
  '#a78bfa': '--sd-a2', '#8b5cf6': '--sd-a2', '#ec4899': '--sd-a2',
  '#f59e0b': '--sd-a4', '#f5a524': '--sd-a4',
  'rgba(22, 27, 34, 0.95)': '--sd-bg'
};

const SD_COLOR_CACHE = {};

function sdColor(token, alpha) {
  const key = token + '|' + alpha + '|' + document.documentElement.getAttribute('data-theme') + '|' + document.documentElement.getAttribute('data-palette');
  if (!(key in SD_COLOR_CACHE)) SD_COLOR_CACHE[key] = sdColorUncached(token, alpha);
  return SD_COLOR_CACHE[key];
}

function sdColorUncached(token, alpha) {
  // Resolve through an element, then normalize through a canvas, so
  // color-mix() and hsl() palettes come back as something ECharts parses.
  const probe = document.createElement('span');
  probe.style.color = 'var(' + token + ')';
  probe.style.display = 'none';
  document.body.appendChild(probe);
  const computed = getComputedStyle(probe).color;
  probe.remove();
  const ctx = document.createElement('canvas').getContext('2d');
  ctx.fillStyle = '#000';
  ctx.fillStyle = computed;
  const hex = ctx.fillStyle;
  if (alpha == null || !/^#[0-9a-f]{6}$/i.test(hex)) return hex;
  const n = parseInt(hex.slice(1), 16);
  return 'rgba(' + (n >> 16 & 255) + ',' + (n >> 8 & 255) + ',' + (n & 255) + ',' + alpha + ')';
}

function sdThemeChartOptions(options) {
  const cache = {};
  const resolve = (token, alpha) => {
    const key = token + '|' + alpha;
    if (!(key in cache)) cache[key] = sdColor(token, alpha);
    return cache[key];
  };
  const walk = (v) => {
    if (typeof v === 'string') {
      const varMatch = v.match(/^var\((--sd-[a-z0-9]+)\)$/);
      if (varMatch) return resolve(varMatch[1]);
      const legacy = SD_LEGACY_CHART_COLORS[v.toLowerCase()];
      if (legacy) return resolve(legacy);
      const rgba = v.match(/^rgba\((\d+),\s*(\d+),\s*(\d+),\s*([\d.]+)\)$/);
      if (rgba) {
        const hex = '#' + [rgba[1], rgba[2], rgba[3]].map(x => Number(x).toString(16).padStart(2, '0')).join('');
        const token = SD_LEGACY_CHART_COLORS[hex];
        if (token) return resolve(token, rgba[4]);
      }
      return v;
    }
    if (Array.isArray(v)) return v.map(walk);
    if (v && typeof v === 'object') {
      const out = {};
      Object.keys(v).forEach(k => { out[k] = walk(v[k]); });
      return out;
    }
    return v;
  };
  const themed = walk(options);
  themed.textStyle = Object.assign({ fontFamily: '-apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif' }, themed.textStyle);
  return themed;
}

function renderEChart(elementId, options) {
  const chartElement = document.getElementById(elementId);
  if (!chartElement) {
    console.error('Chart element not found:', elementId);
    return;
  }
  
  if (typeof echarts === 'undefined') {
    console.error('ECharts library not loaded');
    return;
  }
  
  const chart = echarts.init(chartElement);
  chart.setOption(sdThemeChartOptions(options));
  chartElement.dataset.chartRendered = 'true';
  
  // Handle window resize
  window.addEventListener('resize', () => {
    chart.resize();
  });
  
  return chart;
}

// Server-built chart options can't carry functions, so they carry a `gleanmo`
// hint instead: `{unit: "h"}` appends a unit to tooltip values, and
// `{format: "hms"}` shows seconds as H:MM:SS on the tooltip and y axis.
function formatHMS(v) {
  if (v == null || isNaN(v)) return '—';
  const s = Math.round(v);
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  return h + ':' + String(m).padStart(2, '0') + ':' + String(s % 60).padStart(2, '0');
}

function applyGleanmoChartFormat(options) {
  const hint = options.gleanmo;
  if (!hint) return options;
  delete options.gleanmo;
  const value = function (v) {
    if (Array.isArray(v)) v = v[1];
    if (v == null || isNaN(v)) return '—';
    if (hint.format === 'hms') return formatHMS(v);
    const n = (Math.round(v * 10) / 10).toLocaleString('en-US');
    return hint.unit ? n + ' ' + hint.unit : n;
  };
  options.tooltip = Object.assign({}, options.tooltip, { valueFormatter: value });
  if (hint.format === 'hms' && options.yAxis) {
    options.yAxis.axisLabel = Object.assign({}, options.yAxis.axisLabel, {
      formatter: function (v) { return formatHMS(v).replace(/:\d\d$/, ''); }
    });
  }
  return options;
}

// Text from records (labels, group names) must pass through this before it is
// concatenated into HTML. Server-rendered pages are escaped by Rum; strings
// built here are not, and a label is anything its writer chose to store.
function escapeHtml(value) {
  return String(value).replace(/[&<>"']/g, c => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
  })[c]);
}

function renderEChartFromData(chartElementId, dataElementId) {
  const dataElement = document.getElementById(dataElementId);
  if (!dataElement) {
    console.error('Data element not found:', dataElementId);
    return;
  }

  const dataJson = dataElement.textContent || dataElement.innerText;

  try {
    const options = applyGleanmoChartFormat(JSON.parse(dataJson));
    
    // Add custom styling and tooltip for calendar heatmaps
    if (options.calendar && options.series && options.series[0].type === 'heatmap') {
      
      // Spacedash heatmap: a1 at 35% / 65% / 100% for low, medium, high;
      // --sd-row for empty days (system.md, Information: Heatmap).
      const getActivityColor = (count) => {
        if (!count) return sdColor('--sd-row');
        if (count === 1) return sdColor('--sd-a1', 0.35);
        if (count === 2) return sdColor('--sd-a1', 0.65);
        return sdColor('--sd-a1');
      };

      // Apply colors to data
      if (options.series[0].data) {
        options.series[0].data = options.series[0].data.map(item => ({
          value: item,
          itemStyle: {
            color: getActivityColor(item[1])
          }
        }));
      }
      
      // Enhanced tooltip
      options.tooltip = {
        formatter: function(params) {
          const date = new Date(params.value[0]);
          const count = params.value[1];
          const entityLabels = params.value[2] || {};  // Now expects an object grouped by relationship type
          const entityType = params.value[3] || 'entity';  // Get entity type from data
          
          const dateStr = date.toLocaleDateString('en-US', { 
            weekday: 'long', 
            year: 'numeric', 
            month: 'long', 
            day: 'numeric' 
          });
          
          // Create readable entity name (convert habit-log to habit logs)
          const readableEntityType = entityType.replace('-', ' ') + (count === 1 ? '' : 's');
          
          let tooltip = `<div style="padding: 8px;"><strong>${dateStr}</strong><br/>${escapeHtml(count)} ${escapeHtml(readableEntityType)}`;
          
          // Check if we have grouped relationship data (object) or old format (array)
          if (entityLabels && typeof entityLabels === 'object' && !Array.isArray(entityLabels)) {
            // New grouped format - show each relationship type separately
            const groupKeys = Object.keys(entityLabels);
            if (groupKeys.length > 0) {
              tooltip += '<br/>';
              groupKeys.forEach(groupName => {
                const labels = entityLabels[groupName];
                if (labels && labels.length > 0) {
                  tooltip += `<br/><strong>${escapeHtml(groupName)}:</strong><br/>`;
                  tooltip += labels.map(label => `• ${escapeHtml(label)}`).join('<br/>');
                }
              });
            }
          } else if (entityLabels && Array.isArray(entityLabels) && entityLabels.length > 0) {
            // Backward compatibility for old flat array format
            const labelSectionName = entityType.replace('-log', '').replace('-', ' ') + 's';
            const capitalizedLabel = labelSectionName.charAt(0).toUpperCase() + labelSectionName.slice(1);
            tooltip += `<br/><br/><strong>${escapeHtml(capitalizedLabel)}:</strong><br/>`;
            tooltip += entityLabels.map(label => `• ${escapeHtml(label)}`).join('<br/>');
          }
          
          tooltip += '</div>';
          return tooltip;
        }
      };
    }
    
    return renderEChart(chartElementId, options);
  } catch (error) {
    console.error('Failed to parse chart options:', error);
    console.error('Raw data was:', dataJson);
  }
}

function initializeECharts(root) {
  const scope = root || document;
  const chartElements = scope.querySelectorAll('[data-chart-data]');
  chartElements.forEach(element => {
    if (element.dataset.chartRendered === 'true') return;
    const dataElementId = element.getAttribute('data-chart-data');
    renderEChartFromData(element.id, dataElementId);
  });
}

// Auto-initialize any charts on page load
document.addEventListener('DOMContentLoaded', function() {
  initializeECharts(document);
});

document.addEventListener('htmx:afterSwap', function(event) {
  initializeECharts(event.detail.elt);
});

// Deferred pages (app/deferred.clj): a loader fills regions with
// hx-select-oob and hx-swap none. htmx 1.9 then fires afterSwap/afterSettle
// on the last region only, so re-fire both on every region once the
// loader's request has swapped them in, and every initializer (charts,
// Choices, filters, sortable lists) sees the new content. The initializers
// are idempotent, so the last region's second pass is harmless.
document.addEventListener('htmx:afterRequest', function(event) {
  var loader = event.target;
  if (!loader || !loader.hasAttribute || !loader.hasAttribute('data-deferred-loader')) return;
  if (!event.detail || !event.detail.successful) return;
  (loader.getAttribute('hx-select-oob') || '').split(',').forEach(function(sel) {
    var region = document.querySelector(sel.trim());
    if (!region) return;
    ['htmx:afterSwap', 'htmx:afterSettle'].forEach(function(name) {
      region.dispatchEvent(new CustomEvent(name, {bubbles: true, detail: {elt: region}}));
    });
  });
});

function copyToClipboard(text) {
  if (navigator.clipboard) {
    navigator.clipboard.writeText(text)
      .then(() => console.log('Text copied to clipboard'))
      .catch(err => console.error('Failed to copy text: ', err));
  } else {
    // Fallback for browsers that don't support clipboard API
    const textArea = document.createElement('textarea');
    textArea.value = text;
    textArea.style.position = 'fixed';  // Avoid scrolling to bottom
    document.body.appendChild(textArea);
    textArea.focus();
    textArea.select();
    
    try {
      const successful = document.execCommand('copy');
      console.log(successful ? 'Text copied to clipboard' : 'Copy failed');
    } catch (err) {
      console.error('Failed to copy text: ', err);
    }
    
    document.body.removeChild(textArea);
  }
}

function setURLParameter(paramName, value) {
  console.log("setting url param: ", paramName, value)
  const url = new URL(window.location);
  // if the value is an empty string or null remove it otherwise set it
  if (value === '' || value === null) {
    url.searchParams.delete(paramName);
  } else {
    url.searchParams.set(paramName, value.toString());
  }
  // keep the url bar in sync
  window.history.pushState({}, null, url.toString());
}

// REMOVED: Old CalHeatmap function - replaced by generic ECharts system


function initializeChoices(select) {
  if (select.dataset.choicesInitialized === 'true') {
    return;
  }
  if (typeof Choices === 'undefined') {
    console.error('Choices.js not loaded');
    return;
  }
  const isMultiple = select.multiple;
  const options = {
    searchEnabled: true,
    shouldSort: false,
    placeholder: !!select.dataset.placeholder,
    placeholderValue: select.dataset.placeholder || 'Select…',
    removeItemButton: select.dataset.removeItem === 'true',
    allowHTML: false,
  };
  if (select.dataset.allowClear === 'true' && !isMultiple) {
    options.allowHTML = false;
    options.removeItemButton = true;
  }
  // When the select offers inline create, point a fruitless search at the
  // affordance below it (plain text — allowHTML stays false).
  if (select.closest('[id^="rel-field-"]')?.querySelector('button[hx-get*="/app/crud/inline/"]')) {
    options.noResultsText = 'No results — close this and use “+ Create” below';
  }
  new Choices(select, options);
  select.dataset.choicesInitialized = 'true';
  wireInlineCreateSearch(select);
}

// Bridge "searched for something that doesn't exist" to "create it".
//
// The inline-create trigger below the select (see crud/forms/inputs.clj)
// normally reads "+ New exercise". While a search matches nothing it becomes
// `+ Create "<typed text>"` and passes that text along as the label prefill,
// so creating costs no extra typing.
//
// Deliberately NOT rendered inside the Choices dropdown: doing that needs a
// custom noResultsText returning markup, which requires allowHTML: true —
// and this codebase sets allowHTML: false everywhere on purpose. Repurposing
// the adjacent button keeps that guarantee and stays keyboard reachable.
function wireInlineCreateSearch(select) {
  const container = select.closest('[id^="rel-field-"]');
  if (!container) return;
  const btn = container.querySelector('button[hx-get*="/app/crud/inline/"]');
  if (!btn) return;

  const defaultText = btn.textContent;
  const baseVals = JSON.parse(btn.getAttribute('hx-vals') || '{}');
  let query = '';

  function apply() {
    const q = query.trim();
    const needle = q.toLowerCase();
    // Compare against the real options; Choices keeps the select in sync.
    const hasMatch =
      !needle ||
      Array.from(select.options).some(
        (o) => o.value && o.text.toLowerCase().includes(needle)
      );

    if (q && !hasMatch) {
      btn.textContent = '+ Create "' + q + '"';
      btn.setAttribute('hx-vals', JSON.stringify(Object.assign({}, baseVals, { label: q })));
    } else {
      btn.textContent = defaultText;
      btn.setAttribute('hx-vals', JSON.stringify(baseVals));
    }
  }

  select.addEventListener('search', function (e) {
    const value = (e.detail && e.detail.value) || '';
    // Ignore empty searches. Choices clears its search box when the dropdown
    // closes, which fires search:"" — treating that as the user clearing the
    // box would revert the affordance exactly when they reach for it.
    if (!value) return;
    query = value;
    apply();
  });
  // Deliberately NOT reset on hideDropdown. The open dropdown covers the
  // button, so the user must close it to reach the affordance — resetting
  // there would revert the label at the exact moment they went to click it.
  // Only an actual selection clears the pending search.
  select.addEventListener('choice', function () { query = ''; apply(); });
}

// The inline-create mini-form sits inside the form that needs it and is not a
// <form> itself, so Enter in one of its inputs (a phone keyboard's "Go")
// would submit the enclosing form: on the workout screen, logging the set
// against the previously selected exercise. Enter creates the entity instead.
document.addEventListener('keydown', function (e) {
  if (e.key !== 'Enter' || e.isComposing || e.defaultPrevented) return;
  if (!(e.target instanceof HTMLInputElement) || e.target.closest('.choices')) return;
  const mount = e.target.closest('[data-inline-mount]');
  const create = mount && mount.querySelector('[data-inline-create-submit]');
  if (!create) return;
  e.preventDefault();
  create.click();
});

function initChoicesSelectors(root = document) {
  const selects = root.querySelectorAll('select[data-enhance="choices"]');
  selects.forEach(initializeChoices);
}

document.addEventListener('DOMContentLoaded', function() {
  initChoicesSelectors();
});

document.addEventListener('htmx:afterSettle', function(event) {
  initChoicesSelectors(event.target);
});

// Task Focus filter active state indicators
// Highlights filter fields with non-default values (a1 outline and caps,
// Spacedash v1 — same look as a changed field, without the label suffix).
(function() {
  const FILTER_ACTIVE_CLASS = 'is-active-filter';

  // Default values for each filter field (by element ID)
  const FILTER_DEFAULTS = {
    'task-search': '',
    'task-project': '',
    'task-state': 'any',
    'task-domain': '',
    'task-due-on': '',
    'task-due-status': 'any',
    'task-snoozed': 'any',
    'task-sort': 'created-desc'
  };

  function updateFilterBorder(element) {
    if (!element || !element.id) return;

    const defaultValue = FILTER_DEFAULTS[element.id];
    if (defaultValue === undefined) return;

    const currentValue = element.value || '';
    const isActive = currentValue !== defaultValue;

    if (isActive) {
      element.classList.add(FILTER_ACTIVE_CLASS);
    } else {
      element.classList.remove(FILTER_ACTIVE_CLASS);
    }
    const choicesRoot = element.closest('.choices');
    const inner = choicesRoot && choicesRoot.querySelector('.choices__inner');
    if (inner) inner.classList.toggle(FILTER_ACTIVE_CLASS, isActive);
  }

  function updateAllFilterBorders(root) {
    Object.keys(FILTER_DEFAULTS).forEach(function(id) {
      const element = root.getElementById ? root.getElementById(id) : root.querySelector('#' + id);
      if (element) {
        updateFilterBorder(element);
      }
    });
  }

  function initFilterForm(root) {
    const form = root.getElementById ? root.getElementById('filter-form') : root.querySelector('#filter-form');
    if (!form) return;

    // Update all borders initially
    updateAllFilterBorders(root);

    // Listen for changes on the form
    form.addEventListener('input', function(event) {
      updateFilterBorder(event.target);
    });
    form.addEventListener('change', function(event) {
      updateFilterBorder(event.target);
    });
  }

  // Initialize on page load
  document.addEventListener('DOMContentLoaded', function() {
    initFilterForm(document);
  });

  // Re-initialize after HTMX swaps (in case the form is replaced)
  document.addEventListener('htmx:afterSettle', function(event) {
    updateAllFilterBorders(document);
  });
})();

// Automatic Changed Field Highlighting
//
// Documentation:
// This feature automatically highlights form fields (adds the 'is-changed'
// class) when the user modifies the value away from its original state.
// Spacedash v1: the outline and caps turn a1, and the field's label turns a1
// and gains " · changed" (tailwind.css, .interface-design/system.md).
//
// Mechanism:
// 1. Backend: The `render` methods in `inputs.clj` must add a `data-original-value`
//    attribute to every input/select/textarea.
//    - For enums: Use the stringified keyword (e.g. "inbox").
//    - For boolean: Use "true" or "false".
//    - For textarea: Use the string content (preserved newlines).
//    - For Choices.js (select): Use the value of the option (e.g. uuid string).
//
// 2. Frontend: This JS function finds all elements with `data-original-value`.
//    It compares `element.value` (or `checked` state) against this attribute.
//    - Normalizes newlines (\r\n -> \n) for robust textarea comparison.
//    - Handles multi-select sorting.
//
// Edge Cases:
// - Textarea: Standard HTML `<textarea>` does not have a `value` attribute, but
//   JS `.value` property works. We place content in the body but use `data-original-value`
//   for tracking.
// - Choices.js: Hides the original select. We listen for `addItem` and `removeItem`
//   custom events to detect changes. Visual highlighting is applied to the
//   `.choices__inner` wrapper (found via `.closest('.choices')`), not the hidden select.
//
// Highlights form fields where the current value differs from the original value
(function() {
  const CHANGED_CLASS = 'is-changed';

  // The label that names this field: <label for=id>, else the nearest
  // wrapping <label>, else the first label in the field's own wrapper.
  function fieldLabel(element) {
    if (element.id) {
      const byFor = document.querySelector('label[for="' + CSS.escape(element.id) + '"]');
      if (byFor) return byFor;
    }
    const wrapping = element.closest('label');
    if (wrapping) return null; // the label wraps the input; marking it would mark the input too
    let node = element.closest('.choices') || element;
    for (let i = 0; i < 3 && node.parentElement; i++) {
      node = node.parentElement;
      const labels = node.querySelectorAll(':scope > label, :scope > .form-label');
      if (labels.length === 1) return labels[0];
      if (labels.length > 1) return null;
    }
    return null;
  }

  function updateFieldStatus(element) {
    if (!element.hasAttribute('data-original-value')) return;

    const originalValue = element.getAttribute('data-original-value');
    let currentValue;

    if (element.type === 'checkbox') {
      currentValue = element.checked.toString();
    } else if (element.multiple) {
      // For multi-selects, we need to sort values to match the backend's sorted original string
      const selected = Array.from(element.selectedOptions).map(opt => opt.value);
      selected.sort();
      currentValue = selected.join(',');
    } else {
      currentValue = element.value;
    }

    // Normalize null/undefined to empty string for comparison
    const normOriginal = (originalValue === 'nil' || originalValue === null ? '' : originalValue).replace(/\r\n/g, '\n');
    const normCurrent = (currentValue === null ? '' : currentValue).replace(/\r\n/g, '\n');
    const changed = normOriginal !== normCurrent;

    element.classList.toggle(CHANGED_CLASS, changed);
    // Choices.js hides the select; highlight its visible wrapper instead.
    const choicesRoot = element.closest('.choices');
    if (choicesRoot) {
      const inner = choicesRoot.querySelector('.choices__inner');
      if (inner) inner.classList.toggle(CHANGED_CLASS, changed);
    }
    const label = fieldLabel(element);
    if (label) label.classList.toggle(CHANGED_CLASS, changed);
  }

  function initChangedFieldHighlighting(root = document) {
    const inputs = root.querySelectorAll('[data-original-value]');
    
    inputs.forEach(input => {
      // Check initial state
      updateFieldStatus(input);
      
      // Listen for standard changes
      input.addEventListener('input', () => updateFieldStatus(input));
      input.addEventListener('change', () => updateFieldStatus(input));
      
      // Listen for Choices.js specific events (which don't always bubble as 'change')
      input.addEventListener('addItem', () => updateFieldStatus(input));
      input.addEventListener('removeItem', () => updateFieldStatus(input));
    });
  }

  document.addEventListener('DOMContentLoaded', function() {
    initChangedFieldHighlighting();
  });

  document.addEventListener('htmx:afterSettle', function(event) {
    initChangedFieldHighlighting(event.target);
  });
})();

// Generic List Filtering
//
// An input with data-filter-list="<selector>" filters the descendants of the
// target container that carry data-filter-text: rows whose text does not
// contain the input value (case-insensitive substring) get the 'hidden' class.
// Used by the timer workspace's search-to-start list; CRUD lists can reuse it.
//
// Optional data-filter-empty-limit="<n>" keeps a long list compact at rest:
// with an empty query only the first n matching rows show, and an element in
// the container marked data-filter-more reports how many were collapsed.
// Typing any query lifts the cap and searches the whole list.
(function() {
  function applyFilter(input) {
    var container = document.querySelector(input.getAttribute('data-filter-list'));
    if (!container) return;
    var query = input.value.trim().toLowerCase();
    var limit = parseInt(input.getAttribute('data-filter-empty-limit'), 10);
    var capped = query === '' && limit > 0;
    var shown = 0;
    var collapsed = 0;
    container.querySelectorAll('[data-filter-text]').forEach(function(item) {
      var text = (item.getAttribute('data-filter-text') || '').toLowerCase();
      var matches = query === '' || text.indexOf(query) !== -1;
      var overLimit = matches && capped && shown >= limit;
      if (overLimit) collapsed++;
      if (matches && !overLimit) shown++;
      item.classList.toggle('hidden', !matches || overLimit);
    });
    var note = container.querySelector('[data-filter-more]');
    if (note) {
      note.textContent = collapsed > 0
        ? '+' + collapsed + ' more — type to filter'
        : '';
      note.classList.toggle('hidden', collapsed === 0);
    }
  }

  function initFilterInputs(root) {
    var scope = root || document;
    var inputs = scope.querySelectorAll('input[data-filter-list]');
    inputs.forEach(function(input) {
      if (input.dataset.filterInitialized === 'true') return;
      input.addEventListener('input', function() { applyFilter(input); });
      input.dataset.filterInitialized = 'true';
      applyFilter(input);
    });
  }

  document.addEventListener('DOMContentLoaded', function() {
    initFilterInputs(document);
  });

  document.addEventListener('htmx:afterSettle', function(event) {
    initFilterInputs(event.target);
  });
})();

// Task Today — expand/collapse task row details
function toggleTaskRow(rowId) {
  var details = document.querySelector('#' + rowId + ' .task-row-details');
  if (details) details.classList.toggle('hidden');
}

// Sortable Lists - Generic drag-and-drop reordering
//
// Auto-discovers elements with .sortable-list class and initializes
// SortableJS on them. Reads configuration from data attributes:
// - data-sortable-endpoint: URL to POST new order to
//
// Each draggable item should have:
// - .sortable-item class
// - data-sortable-id attribute with unique ID
//
// On drop, POSTs { ids: ["id1", "id2", ...] } to the endpoint.
// The endpoint should return updated HTML for HTMX to swap.
(function() {
  function initSortableList(container) {
    // Skip if already initialized or Sortable not loaded
    if (container.dataset.sortableInitialized === 'true') return;
    if (typeof Sortable === 'undefined') {
      console.warn('SortableJS not loaded, skipping sortable init');
      return;
    }

    const endpoint = container.dataset.sortableEndpoint;
    if (!endpoint) {
      console.warn('Sortable container missing data-sortable-endpoint');
      return;
    }

    new Sortable(container, {
      animation: 150,
      handle: '.drag-handle',
      draggable: '.sortable-item',
      ghostClass: 'sortable-ghost',
      chosenClass: 'sortable-chosen',
      dragClass: 'sortable-drag',
      onEnd: function() {
        const items = container.querySelectorAll('.sortable-item[data-sortable-id]');
        const ids = Array.from(items).map(el => el.dataset.sortableId);

        // Get CSRF token from the page (Biff includes it in hidden inputs)
        const csrfToken = document.querySelector('input[name="__anti-forgery-token"]')?.value;
        const values = { ids: JSON.stringify(ids) };
        if (csrfToken) {
          values['__anti-forgery-token'] = csrfToken;
        }

        // POST to endpoint with HTMX
        htmx.ajax('POST', endpoint, {
          target: container.closest('[id]') || container,
          swap: 'outerHTML',
          values: values
        });
      }
    });

    container.dataset.sortableInitialized = 'true';
  }

  function initAllSortableLists(root = document) {
    const containers = root.querySelectorAll('.sortable-list');
    containers.forEach(initSortableList);
  }

  // Initialize on page load
  document.addEventListener('DOMContentLoaded', function() {
    initAllSortableLists();
  });

  // Re-initialize after HTMX swaps
  document.addEventListener('htmx:afterSettle', function(event) {
    initAllSortableLists(event.target);
    // Also check if the swapped content itself is a sortable list
    if (event.target.classList && event.target.classList.contains('sortable-list')) {
      initSortableList(event.target);
    }
  });
})();

// Double-submit guard: once a form has been submitted, further submits are
// swallowed until the page navigates away.
//
// This exists because timer Start had no feedback on a slow round trip — the
// tap looked like it hadn't registered, a second tap followed, and two timers
// were created. The server-side guard in timer/routes.clj catches duplicates
// that reach it; this one keeps the second tap from being sent at all, and is
// the only half that addresses why the tap happened.
(function() {
  // Long enough to cover a slow round trip, short enough that a form is never
  // stranded if navigation simply never happens (offline, blocked, a response
  // that downloads instead of navigating).
  var BUSY_MS = 8000;

  function isHtmxDriven(form) {
    return form.hasAttribute('hx-post') || form.hasAttribute('hx-get') ||
           form.hasAttribute('data-hx-post') || form.hasAttribute('data-hx-get');
  }

  function unlock(form) {
    delete form.dataset.submitting;
    var busy = form.querySelectorAll('.is-submitting');
    for (var i = 0; i < busy.length; i++) {
      busy[i].classList.remove('is-submitting');
    }
  }

  document.addEventListener('submit', function(event) {
    var form = event.target;
    if (!(form instanceof HTMLFormElement)) return;

    // htmx owns its own request lifecycle and offers hx-disabled-elt for this.
    // Locking an htmx form here would strand it: no navigation follows, so
    // nothing would ever clear the lock.
    if (isHtmxDriven(form) || event.defaultPrevented) return;

    // Escape hatch for a form that legitimately submits more than once.
    if (form.hasAttribute('data-allow-resubmit')) return;

    if (form.dataset.submitting === 'true') {
      event.preventDefault();
      return;
    }

    form.dataset.submitting = 'true';

    // Deliberately a class and never `disabled`. A disabled submitter is
    // omitted from the form data, and several buttons here carry their payload
    // as name/value — the timers workspace submits parent-id that way. Class
    // changes cannot affect serialization; `disabled` would break start
    // outright.
    if (event.submitter) event.submitter.classList.add('is-submitting');

    window.setTimeout(function() { unlock(form); }, BUSY_MS);
  });

  // Back/forward cache restores the previous DOM with the lock still set,
  // leaving the form permanently unsubmittable.
  window.addEventListener('pageshow', function(event) {
    if (!event.persisted) return;
    var forms = document.querySelectorAll('form[data-submitting]');
    for (var i = 0; i < forms.length; i++) unlock(forms[i]);
  });
})();

// Goals list and goal page (roadmap/090, roadmap/091).
//
// A click anywhere on a list row opens its goal, except on the pin toggle.
// On the goal page, ruler mark labels that would overlap drop into lower
// lanes, and the ruler grows to fit them (mockups/2026-10-goal-card 05–06).
(function () {
  document.addEventListener('click', function (e) {
    var row = e.target.closest('[data-goal-row]');
    if (!row || e.target.closest('a, button, form')) return;
    var link = row.querySelector('a[data-goal-link]');
    if (link) link.click();
  });

  function laneRulers(root) {
    (root || document).querySelectorAll('[data-goal-ruler]').forEach(function (ruler) {
      var placed = [];
      var lanes = 0;
      ruler.querySelectorAll('.goal-ruler-mark.down').forEach(function (mark) {
        var label = mark.querySelector(':scope > span');
        for (var lane = 0; lane < 5; lane++) {
          mark.style.setProperty('--lane', lane);
          var r = label.getBoundingClientRect();
          var clash = placed.some(function (q) {
            return q.lane === lane && r.left < q.right + 10 && r.right > q.left - 10;
          });
          if (!clash) {
            placed.push({ lane: lane, left: r.left, right: r.right });
            lanes = Math.max(lanes, lane);
            break;
          }
        }
      });
      ruler.style.height = (5 + lanes * 2.5) + 'rem';
    });
  }

  document.addEventListener('DOMContentLoaded', function () { laneRulers(document); });
  document.addEventListener('htmx:afterSettle', function (e) { laneRulers(e.target); });
  var resizeTimer;
  window.addEventListener('resize', function () {
    clearTimeout(resizeTimer);
    resizeTimer = setTimeout(function () { laneRulers(document); }, 100);
  });

  // Delegated, so one listener serves every activity strip on the page.
  document.addEventListener('focusin', function (e) {
    var cell = e.target.closest('[data-activity-cell]');
    if (!cell) return;
    var panel = cell.closest('[data-goal-activity]');
    if (!panel) return;
    panel.querySelectorAll('[data-activity-cell]').forEach(function (other) {
      other.tabIndex = other === cell ? 0 : -1;
    });
    panel.querySelector('[data-activity-readout]').textContent = cell.getAttribute('aria-label');
  });

  document.addEventListener('keydown', function (e) {
    var cell = e.target.closest('[data-activity-cell]');
    if (!cell || e.altKey || e.ctrlKey || e.metaKey || e.shiftKey) return;
    var panel = cell.closest('[data-goal-activity]');
    if (!panel) return;
    var cells = Array.prototype.slice.call(panel.querySelectorAll('[data-activity-cell]'));
    var index = cells.indexOf(cell);
    switch (e.key) {
      case 'ArrowLeft': index = Math.max(0, index - 1); break;
      case 'ArrowRight': index = Math.min(cells.length - 1, index + 1); break;
      case 'Home': index = 0; break;
      case 'End': index = cells.length - 1; break;
      default: return;
    }
    e.preventDefault();
    cells[index].focus();
  });
})();

// Spacedash appearance (mode, palette, frame), stored per device.
//
// ui.clj applies the stored values to <html> before first paint; these
// controls change them. Any element with data-sd-pref="theme|palette|frame"
// and data-value sets that preference on click; elements in the same group
// get aria-pressed. An <input type="color" data-sd-custom> derives a custom
// palette from one hex (formula in .interface-design/system.md).
(function() {
  const KEYS = { theme: 'sd-theme', palette: 'sd-palette', frame: 'sd-frame' };
  const DEFAULTS = { theme: 'auto', palette: 'classic', frame: 'segmented' };

  function read(pref) {
    try { return localStorage.getItem(KEYS[pref]) || DEFAULTS[pref]; } catch (e) { return DEFAULTS[pref]; }
  }

  function write(pref, value) {
    try { localStorage.setItem(KEYS[pref], value); } catch (e) { /* per-device convenience only */ }
  }

  function hexToHsl(hex) {
    const n = parseInt(hex.replace('#', ''), 16);
    const r = (n >> 16 & 255) / 255, g = (n >> 8 & 255) / 255, b = (n & 255) / 255;
    const max = Math.max(r, g, b), min = Math.min(r, g, b);
    const l = (max + min) / 2;
    let h = 0, s = 0;
    if (max !== min) {
      const d = max - min;
      s = l > 0.5 ? d / (2 - max - min) : d / (max + min);
      h = max === r ? (g - b) / d + (g < b ? 6 : 0) : max === g ? (b - r) / d + 2 : (r - g) / d + 4;
      h *= 60;
    }
    return [h, s, l];
  }

  function customVars(hex) {
    const [h, s] = hexToHsl(hex);
    const S = Math.max(s, 0.35);
    const c = (dh, sat, l) => 'hsl(' + ((h + dh) % 360).toFixed(1) + ' ' + (sat * 100).toFixed(1) + '% ' + l + '%)';
    return {
      '--sd-a1': c(0, S, 67),
      '--sd-a2': c(290, S * 0.45, 72),
      '--sd-a3': c(200, S * 0.80, 74),
      '--sd-a4': c(12, S * 0.85, 80),
      '--sd-hl': c(15, S, 88),
      '--sd-warn': '#e0665e'
    };
  }

  function clearCustom(root) {
    ['--sd-a1', '--sd-a2', '--sd-a3', '--sd-a4', '--sd-hl', '--sd-warn'].forEach(k => root.style.removeProperty(k));
  }

  function apply(pref, value) {
    const root = document.documentElement;
    if (pref === 'theme') {
      if (value === 'light' || value === 'dark') root.setAttribute('data-theme', value);
      else root.removeAttribute('data-theme');
      // Keep the PWA window/status bar on --sd-bg; 'auto' falls back to each meta's media default.
      document.querySelectorAll('meta[name=theme-color]').forEach(m => {
        const mode = value === 'light' || value === 'dark' ? value : (m.media.includes('light') ? 'light' : 'dark');
        m.content = mode === 'light' ? '#f7f4ee' : '#141413';
      });
    } else if (pref === 'palette') {
      root.setAttribute('data-palette', value);
      clearCustom(root);
      if (value === 'custom') {
        try {
          const vars = JSON.parse(localStorage.getItem('sd-custom-vars') || 'null');
          if (vars) Object.keys(vars).forEach(k => root.style.setProperty(k, vars[k]));
        } catch (e) { /* ignore */ }
      }
    } else if (pref === 'frame') {
      if (value === 'solid') root.setAttribute('data-frame', 'solid');
      else root.removeAttribute('data-frame');
    }
  }

  function syncControls(root) {
    root.querySelectorAll('[data-sd-pref]').forEach(el => {
      const pref = el.getAttribute('data-sd-pref');
      el.setAttribute('aria-pressed', String(read(pref) === el.getAttribute('data-value')));
    });
    root.querySelectorAll('input[data-sd-custom]').forEach(el => {
      try { el.value = localStorage.getItem('sd-custom-hex') || el.value; } catch (e) { /* ignore */ }
    });
  }

  document.addEventListener('click', function(event) {
    const el = event.target.closest('[data-sd-pref]');
    if (!el) return;
    const pref = el.getAttribute('data-sd-pref');
    const value = el.getAttribute('data-value');
    write(pref, value);
    apply(pref, value);
    syncControls(document);
  });

  document.addEventListener('input', function(event) {
    const el = event.target;
    if (!el.matches || !el.matches('input[data-sd-custom]')) return;
    const vars = customVars(el.value);
    try {
      localStorage.setItem('sd-custom-hex', el.value);
      localStorage.setItem('sd-custom-vars', JSON.stringify(vars));
    } catch (e) { /* ignore */ }
    write('palette', 'custom');
    apply('palette', 'custom');
    syncControls(document);
  });

  document.addEventListener('DOMContentLoaded', () => syncControls(document));
  document.addEventListener('htmx:afterSettle', (event) => syncControls(event.target));
})();
