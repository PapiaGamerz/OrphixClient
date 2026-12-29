/* Two small touches, both optional: the page reads fine with JavaScript off. */

// The nav gains its border once the page has moved, so it does not float unanchored.
const nav = document.getElementById('nav');
if (nav) {
  const onScroll = () => nav.classList.toggle('scrolled', window.scrollY > 8);
  onScroll();
  addEventListener('scroll', onScroll, { passive: true });
}

// Cards fade in as they arrive. Anything already on screen shows at once, and with
// reduced motion asked for, the CSS has already shown everything.
const reveals = document.querySelectorAll('.reveal');
if (reveals.length && 'IntersectionObserver' in window
    && !matchMedia('(prefers-reduced-motion: reduce)').matches) {
  const io = new IntersectionObserver((entries) => {
    entries.forEach((e, i) => {
      if (!e.isIntersecting) return;
      e.target.style.transitionDelay = `${Math.min(i * 60, 240)}ms`;
      e.target.classList.add('in');
      io.unobserve(e.target);
    });
  }, { rootMargin: '0px 0px -8% 0px', threshold: .08 });
  reveals.forEach((el) => io.observe(el));
} else {
  reveals.forEach((el) => el.classList.add('in'));
}
