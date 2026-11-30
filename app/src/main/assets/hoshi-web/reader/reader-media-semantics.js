(function(global) {
  'use strict';

  var SVG_NAMESPACE = 'http://www.w3.org/2000/svg';
  var GAIJI_TEXT_COLOR_FILTER_ID = 'hoshi-gaiji-text-color-filter';
  var TEXT_COLOR_IMAGE_CLASS = 'hoshi-text-color-image';
  var MAX_COLOR_SAMPLE_PIXELS = 262144;

  function documentForNode(node) {
    return (node && node.ownerDocument) || global.document || (typeof document !== 'undefined' ? document : null);
  }

  function isGaijiImage(img) {
    if (!img) return false;
    var className = img.getAttribute ? img.getAttribute('class') : '';
    if (!className) className = img.className;
    return String(className || '')
      .split(/\s+/)
      .some(function(token) { return token.toLowerCase().indexOf('gaiji') >= 0; });
  }

  var imageReferenceCounts = global.hoshiReaderImageReferenceCounts || {};
  var imageReferenceCountsPromise;

  function setImageReferenceCounts(counts) {
    imageReferenceCounts = counts || {};
  }

  function loadImageReferenceCounts() {
    if (!imageReferenceCountsPromise) {
      imageReferenceCountsPromise = global.hoshiReaderImageReferenceCounts || typeof global.fetch !== 'function'
        ? Promise.resolve()
        : global.fetch('https://appassets.androidplatform.net/reader-media/image-references.json')
          .then(function(response) { return response.ok ? response.json() : null; })
          .then(setImageReferenceCounts)
          .catch(function() { /* Unknown counts preserve ordinary image holds. */ });
    }
    return imageReferenceCountsPromise;
  }

  function shouldHoldMedia(element) {
    if (!element) return true;
    var tag = String(element.tagName || '').toLowerCase();
    if (tag === 'img' && isGaijiImage(element)) return false;
    if (tag === 'picture' || tag === 'svg') {
      var descendants = Array.from(element.querySelectorAll ? element.querySelectorAll('*') : []);
      if (tag === 'svg' && descendants.some(function(child) {
        return ['path', 'rect', 'circle', 'ellipse', 'line', 'polyline', 'polygon', 'text', 'use', 'foreignobject'].indexOf(String(child.tagName || '').toLowerCase()) >= 0;
      })) return true;
      var images = descendants.filter(function(child) {
        return ['img', 'image'].indexOf(String(child.tagName || '').toLowerCase()) >= 0;
      });
      return !images.length || images.some(shouldHoldMedia);
    }
    if (tag !== 'img' && tag !== 'image') return true;
    var source = tag === 'img' ? imageSource(element) : svgImageSource(element);
    if (!source) return true;
    try {
      var doc = documentForNode(element);
      var url = new URL(source, doc && doc.baseURI);
      if (url.origin !== 'https://appassets.androidplatform.net' || url.pathname.indexOf('/epub/') !== 0) return true;
      var path = decodeURIComponent(url.pathname.slice('/epub/'.length));
      return !(Number(imageReferenceCounts[path]) >= 3);
    } catch (_error) {
      return true;
    }
  }

  function isLargeImage(img) {
    return Number(img && img.naturalWidth || 0) > 256 || Number(img && img.naturalHeight || 0) > 256;
  }

  function appendSvgElement(parent, tagName, attributes) {
    var element = parent.ownerDocument.createElementNS(SVG_NAMESPACE, tagName);
    Object.keys(attributes || {}).forEach(function(name) {
      element.setAttribute(name, attributes[name]);
    });
    parent.appendChild(element);
    return element;
  }

  function ensureGaijiTextColorFilter(doc) {
    if (!doc || !doc.documentElement || !doc.createElementNS) return;
    if (doc.getElementById && doc.getElementById(GAIJI_TEXT_COLOR_FILTER_ID)) return;

    var svg = doc.createElementNS(SVG_NAMESPACE, 'svg');
    svg.setAttribute('width', '0');
    svg.setAttribute('height', '0');
    svg.setAttribute('aria-hidden', 'true');
    svg.setAttribute('focusable', 'false');
    svg.setAttribute(
      'style',
      'position: absolute !important; width: 0 !important; height: 0 !important; ' +
        'overflow: hidden !important; pointer-events: none !important'
    );

    var filter = appendSvgElement(svg, 'filter', {
      id: GAIJI_TEXT_COLOR_FILTER_ID,
      x: '-10%',
      y: '-10%',
      width: '120%',
      height: '120%',
      'color-interpolation-filters': 'sRGB'
    });
    appendSvgElement(filter, 'feColorMatrix', {
      'in': 'SourceGraphic',
      result: 'inverseLuminance',
      type: 'matrix',
      values: '0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 -0.2126 -0.7152 -0.0722 0 1'
    });
    appendSvgElement(filter, 'feComposite', {
      'in': 'inverseLuminance',
      in2: 'SourceAlpha',
      operator: 'in',
      result: 'glyphMask'
    });
    var componentTransfer = appendSvgElement(filter, 'feComponentTransfer', {
      'in': 'glyphMask',
      result: 'solidStrokeMask'
    });
    appendSvgElement(componentTransfer, 'feFuncA', {
      type: 'linear',
      slope: '1.1'
    });
    appendSvgElement(filter, 'feFlood', {
      result: 'textColor',
      style: 'flood-color: var(--hoshi-text-color)'
    });
    appendSvgElement(filter, 'feComposite', {
      'in': 'textColor',
      in2: 'solidStrokeMask',
      operator: 'in'
    });
    doc.documentElement.appendChild(svg);
  }

  function isEmbeddedInText(img) {
    if (!img || !img.closest) return false;
    var container = img.closest('p, li, dt, dd, blockquote');
    return !!(container && /\S/.test(String(container.textContent || '')));
  }

  function isTransparentMonochromeImage(img) {
    if (!isEmbeddedInText(img)) return false;
    var width = Number(img.naturalWidth) || 0;
    var height = Number(img.naturalHeight) || 0;
    var doc = documentForNode(img);
    if (!width || !height || !doc || !doc.createElement) return false;

    try {
      var scale = Math.min(1, Math.sqrt(MAX_COLOR_SAMPLE_PIXELS / (width * height)));
      var canvas = doc.createElement('canvas');
      canvas.width = Math.max(1, Math.round(width * scale));
      canvas.height = Math.max(1, Math.round(height * scale));
      var context = canvas.getContext && canvas.getContext('2d', { willReadFrequently: true });
      if (!context) return false;
      context.drawImage(img, 0, 0, canvas.width, canvas.height);
      var pixels = context.getImageData(0, 0, canvas.width, canvas.height).data;
      var pixelCount = canvas.width * canvas.height;
      var visibleCount = 0;
      var transparentCount = 0;
      for (var index = 0; index < pixels.length; index += 4) {
        var alpha = pixels[index + 3];
        if (alpha <= 16) {
          transparentCount += 1;
          continue;
        }
        visibleCount += 1;
        var red = pixels[index];
        var green = pixels[index + 1];
        var blue = pixels[index + 2];
        if (Math.max(red, green, blue) - Math.min(red, green, blue) > 12) return false;
      }
      return visibleCount > 0 && transparentCount >= Math.ceil(pixelCount * 0.05);
    } catch (_error) {
      return false;
    }
  }

  function markTextColorImage(img) {
    if (isGaijiImage(img) || isTransparentMonochromeImage(img)) {
      img.classList.add(TEXT_COLOR_IMAGE_CLASS);
    }
  }

  function replaceFailedGaiji(img) {
    if (!isGaijiImage(img) || !img.parentNode) return;
    var doc = documentForNode(img);
    if (!doc || !doc.createElement) return;
    var alt = (img.getAttribute && img.getAttribute('alt')) || '';
    if (!alt.trim()) return;
    var fallback = doc.createElement('span');
    fallback.className = 'hoshi-gaiji-fallback';
    if (Array.from(alt.trim()).length === 1) {
      fallback.classList.add('hoshi-gaiji-fallback-single');
    }
    fallback.setAttribute('data-hoshi-gaiji-alt', alt);
    img.parentNode.insertBefore(fallback, img);
    img.parentNode.removeChild(img);
  }

  function imageSource(img) {
    return (img && (img.currentSrc || img.src || (img.getAttribute && img.getAttribute('src')))) || '';
  }

  function svgImageSource(svgImage) {
    if (!svgImage) return '';
    return svgImage.href && svgImage.href.baseVal
      ? svgImage.href.baseVal
      : ((svgImage.getAttribute && (svgImage.getAttribute('href') || svgImage.getAttribute('xlink:href') || svgImage.getAttribute('data-hoshi-image-href'))) || '');
  }

  function postImageBridge(src, imageBridge, doc) {
    var bridge = imageBridge || global.HoshiReaderImage;
    if (bridge && bridge.postMessage) {
      bridge.postMessage(new URL(src, doc && doc.baseURI ? doc.baseURI : undefined).href);
    }
  }

  var liveBlurTargets;
  var liveBlurEnabled;

  function applyImageBlur(element, wrap, enabled) {
    if (!enabled) {
      element.classList.remove('blurred');
      var wrapper = element.hoshiReaderBlurWrapper;
      if (wrapper && wrapper.parentNode && element.parentNode === wrapper) {
        wrapper.parentNode.insertBefore(element, wrapper);
        wrapper.parentNode.removeChild(wrapper);
        element.hoshiReaderBlurWrapper = null;
      }
      return;
    }
    element.classList.add('blurred');
    if (wrap && element.parentNode && !element.parentElement?.classList.contains('blur-wrapper')) {
      var wrapper = documentForNode(element).createElement('span');
      wrapper.className = 'blur-wrapper';
      element.parentNode.insertBefore(wrapper, element);
      wrapper.appendChild(element);
      element.hoshiReaderBlurWrapper = wrapper;
    }
  }

  function setImageBlur(enabled) {
    if (!liveBlurTargets || liveBlurEnabled === enabled) return;
    liveBlurEnabled = enabled;
    liveBlurTargets.forEach(function(wrap, element) { applyImageBlur(element, wrap, enabled); });
  }

  var HOLD_UNBLUR_MS = 650;

  function showHoldUnblurRing(doc, clientX, clientY) {
    removeHoldUnblurRing(doc);
    if (!doc || !doc.createElement) return null;
    var host = doc.createElement('div');
    if (!host || !host.style) return null;
    host.className = 'hoshi-blur-hold-ring';
    host.style.cssText = 'position:fixed;z-index:2147483640;pointer-events:none;width:72px;height:72px;margin-left:-36px;margin-top:-36px;left:' + clientX + 'px;top:' + clientY + 'px;';
    host.innerHTML =
      '<svg width="72" height="72" viewBox="0 0 72 72">' +
      '<circle cx="36" cy="36" r="30" fill="rgba(0,0,0,0.45)" stroke="rgba(255,255,255,0.28)" stroke-width="5"/>' +
      '<circle class="hoshi-blur-hold-arc" cx="36" cy="36" r="30" fill="none" stroke="#ffffff" stroke-width="5" stroke-linecap="round" ' +
      'stroke-dasharray="188.5" stroke-dashoffset="188.5" transform="rotate(-90 36 36)" ' +
      'style="transition:stroke-dashoffset ' + HOLD_UNBLUR_MS + 'ms linear;"/>' +
      '</svg>';
    (doc.body || doc.documentElement).appendChild(host);
    var arc = host.querySelector('.hoshi-blur-hold-arc');
    if (arc && typeof global.requestAnimationFrame === 'function') {
      global.requestAnimationFrame(function() {
        global.requestAnimationFrame(function() { arc.style.strokeDashoffset = '0'; });
      });
    }
    return host;
  }

  function removeHoldUnblurRing(doc) {
    if (!doc || !doc.querySelectorAll) return;
    doc.querySelectorAll('.hoshi-blur-hold-ring').forEach(function(node) { node.remove(); });
  }

  function setupReaderImage(element, src, options) {
    options = options || {};
    if (!element || !src || element.hoshiReaderImageSetup) return;
    element.hoshiReaderImageSetup = true;
    var blurElement = options.blurElement || element;
    if (liveBlurTargets) {
      // Several <image> nodes may share one SVG. Register its visual state only once.
      if (!liveBlurTargets.has(blurElement)) {
        liveBlurTargets.set(blurElement, options.wrap);
        if (liveBlurEnabled) applyImageBlur(blurElement, options.wrap, true);
      }
    } else if (options.blurImages) {
      applyImageBlur(blurElement, options.wrap, true);
    }

    var holdTimer = null;
    var suppressTrailingClickUntil = 0;
    var holdStartX = 0;
    var holdStartY = 0;
    var holdActive = false;

    function cancelHold() {
      holdActive = false;
      if (holdTimer !== null) {
        clearTimeout(holdTimer);
        holdTimer = null;
      }
      removeHoldUnblurRing(documentForNode(element));
    }

    function startHold(clientX, clientY) {
      if (holdActive) return;
      var isBlurred = blurElement.classList.contains('blurred');
      holdActive = true;
      holdStartX = clientX || 0;
      holdStartY = clientY || 0;
      var doc = documentForNode(element);
      showHoldUnblurRing(doc, holdStartX, holdStartY);
      holdTimer = setTimeout(function() {
        holdTimer = null;
        holdActive = false;
        suppressTrailingClickUntil = Date.now() + 350;
        removeHoldUnblurRing(doc);
        if (isBlurred) {
          blurElement.classList.remove('blurred');
          blurElement.setAttribute('data-hoshi-unblurred-by-hold', 'true');
        } else {
          postImageBridge(src, options.imageBridge, doc);
        }
      }, HOLD_UNBLUR_MS);
    }

    function moveHold(clientX, clientY) {
      if (!holdActive || holdTimer === null) return;
      var dx = (clientX || 0) - holdStartX;
      var dy = (clientY || 0) - holdStartY;
      if (dx * dx + dy * dy > 784) cancelHold();
    }

    var targets = blurElement !== element ? [element, blurElement] : [element];
    targets.forEach(function(target) {
      target.addEventListener('contextmenu', function(event) {
        event.preventDefault();
        event.stopPropagation();
      });
      target.addEventListener('dragstart', function(event) {
        event.preventDefault();
      });
      target.addEventListener('touchstart', function(event) {
        var touch = event.touches && event.touches[0];
        if (!touch) return;
        startHold(touch.clientX, touch.clientY);
      }, { passive: true });
      target.addEventListener('touchmove', function(event) {
        var touch = event.touches && event.touches[0];
        if (!touch) return;
        moveHold(touch.clientX, touch.clientY);
      }, { passive: true });
      target.addEventListener('touchend', cancelHold, { passive: true });
      target.addEventListener('touchcancel', cancelHold, { passive: true });
      target.addEventListener('pointerdown', function(event) {
        if (event.pointerType === 'touch') return;
        startHold(event.clientX, event.clientY);
      });
      target.addEventListener('pointermove', function(event) {
        if (event.pointerType === 'touch') return;
        moveHold(event.clientX, event.clientY);
      });
      target.addEventListener('pointerup', function(event) {
        if (event.pointerType === 'touch') return;
        cancelHold();
      });
      target.addEventListener('pointercancel', function(event) {
        if (event.pointerType === 'touch') return;
        cancelHold();
      });
    });

    element.addEventListener('click', function(event) {
      event.preventDefault();
      event.stopPropagation();
      if (Date.now() < suppressTrailingClickUntil) {
        suppressTrailingClickUntil = 0;
        return;
      }
      if (blurElement.getAttribute('data-hoshi-unblurred-by-hold') === 'true') {
        blurElement.removeAttribute('data-hoshi-unblurred-by-hold');
        blurElement.classList.add('blurred');
        return;
      }
      var doc = documentForNode(element);
      var bridge = options.imageBridge || doc.defaultView?.HoshiReaderImage || global.HoshiReaderImage;
      if (bridge && typeof bridge.advancePage === 'function') {
        bridge.advancePage();
      } else {
        postImageBridge(src, options.imageBridge, doc);
      }
    });
  }

  function hasImageOnNextPage(doc) {
    doc = doc || global.document;
    if (!doc || !doc.querySelectorAll) return false;
    var vw = global.innerWidth || 0;
    var vh = global.innerHeight || 0;
    if (vw <= 0 || vh <= 0) return false;
    var isVertical = !!(global.hoshiReader && typeof global.hoshiReader.isVertical === 'function' && global.hoshiReader.isVertical());
    var candidates = Array.from(doc.querySelectorAll('img, svg'));
    for (var i = 0; i < candidates.length; i++) {
      var el = candidates[i];
      if (el.classList && (el.classList.contains('hoshi-text-color-image') || el.classList.contains('hoshi-blur-hold-ring'))) continue;
      if (el.tagName && el.tagName.toLowerCase() === 'svg' && !el.querySelector('image')) continue;
      var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
      if (!rect || rect.width < 48 || rect.height < 48) continue;
      if (isVertical) {
        // Vertical RTL: next page is to the left of the current viewport (-vw .. 0).
        if (rect.right > -vw - 4 && rect.left < -4 && rect.bottom > 0 && rect.top < vh) return true;
      } else {
        // Horizontal LTR: next page is to the right of the current viewport (vw .. 2*vw).
        if (rect.left < vw * 2 + 4 && rect.right > vw + 4 && rect.bottom > 0 && rect.top < vh) return true;
      }
    }
    return false;
  }

  // SVG image elements lack HTML's loading attribute. Observe the sized SVG viewport,
  // which also works when the unloaded raster has no bounds of its own.
  var svgObserver;
  var pendingBookSvg = new Set();

  function loadSvgImages(svg) {
    svg.querySelectorAll('image[data-hoshi-image-href]').forEach(function(image) {
      image.setAttribute('href', image.getAttribute('data-hoshi-image-href'));
      image.removeAttribute('data-hoshi-image-href');
    });
  }

  function deferSvgImages(svg) {
    if (!global.IntersectionObserver) {
      loadSvgImages(svg);
      return;
    }
    if (!svgObserver) {
      svgObserver = new global.IntersectionObserver(function(entries) {
        entries.forEach(function(entry) {
          if (!entry.isIntersecting) return;
          loadSvgImages(entry.target);
          svgObserver.unobserve(entry.target);
        });
      }, { root: documentForNode(svg).body, rootMargin: '100%' });
    }
    svgObserver.observe(svg);
  }

  function setupSvgImages(scope, options) {
    var svgImages = Array.from(scope.querySelectorAll ? scope.querySelectorAll('svg image') : []);
    svgImages.forEach(function(svgImage) {
      var svg = svgImage.closest && svgImage.closest('svg');
      if (!svg) return;
      if (svgImage.getAttribute('data-hoshi-image-href')) pendingBookSvg.add(svg);
      if (svg.getAttribute('preserveAspectRatio') === 'none') {
        svg.setAttribute('preserveAspectRatio', 'xMidYMid meet');
      }
      setupReaderImage(svgImage, svgImageSource(svgImage), {
        blurImages: options.blurImages,
        imageBridge: options.imageBridge,
        wrap: false,
        blurElement: svg
      });
    });
  }

  function observeBookImagesAtReadingPosition() {
    pendingBookSvg.forEach(deferSvgImages);
    pendingBookSvg.clear();
  }

  function setupImage(img, options, resolve) {
    var setupIllustration = function() {
      img.classList.add('block-img');
      setupReaderImage(img, imageSource(img), {
        blurImages: options.blurImages,
        imageBridge: options.imageBridge,
        wrap: true
      });
    };
    if (img.hasAttribute?.('data-hoshi-sized-art')) setupIllustration();
    var mark = function() {
      markTextColorImage(img);
      if (!isGaijiImage(img) && isLargeImage(img)) setupIllustration();
      if (resolve) resolve();
    };
    var fail = function() {
      replaceFailedGaiji(img);
      if (resolve) resolve();
    };
    if (img.complete) {
      if ((Number(img.naturalWidth) || 0) > 0) {
        mark();
      } else {
        fail();
      }
      return;
    }
    img.onload = mark;
    img.onerror = fail;
  }

  function setupReaderImages(scope, options) {
    options = options || {};
    scope = scope || global.document || (typeof document !== 'undefined' ? document : null);
    if (!scope || !scope.querySelectorAll) return Promise.resolve();
    if (options.liveBlur && !liveBlurTargets) {
      liveBlurTargets = new Map();
      liveBlurEnabled = !!options.blurImages;
    }
    ensureGaijiTextColorFilter(documentForNode(scope));
    setupSvgImages(scope, options);
    var images = Array.from(scope.querySelectorAll('img'));
    var waitForImages = options.waitForImages !== false;
    if (!waitForImages) {
      images.forEach(function(img) { setupImage(img, options, null); });
      return Promise.resolve();
    }
    return Promise.all(images.map(function(img) {
      return new Promise(function(resolve) {
        setupImage(img, options, resolve);
      });
    }));
  }

  global.hoshiReaderMediaSemantics = {
    isGaijiImage: isGaijiImage,
    setImageReferenceCounts: setImageReferenceCounts,
    loadImageReferenceCounts: loadImageReferenceCounts,
    shouldHoldMedia: shouldHoldMedia,
    setImageBlur: setImageBlur,
    hasImageOnNextPage: hasImageOnNextPage,
    setupReaderImage: setupReaderImage,
    observeBookImagesAtReadingPosition: observeBookImagesAtReadingPosition,
    setupReaderImages: setupReaderImages
  };
})(window);
