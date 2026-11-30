(ns emogram.client.gram.fit
  "Fitting a Sticky's text on screen.")

(defn fit-font!
  "Shrinks (or grows) an element's font so its text fits the box. Returns true if the text
  still overflows at the smallest size, so the note can scroll and show …more."
  ([el] (fit-font! el 10 30))
  ([^js el lo hi]
   (let [fits? #(and (<= (.-scrollHeight el) (inc (.-clientHeight el)))
                     (<= (.-scrollWidth el) (inc (.-clientWidth el))))
         size (loop [lo lo hi hi]
                (if (< lo hi)
                  (let [mid (js/Math.ceil (/ (+ lo hi) 2))]
                    (set! (.. el -style -fontSize) (str mid "px"))
                    (if (fits?) (recur mid hi) (recur lo (dec mid))))
                  lo))]
     (set! (.. el -style -fontSize) (str size "px"))
     (> (.-scrollHeight el) (inc (.-clientHeight el))))))

(defn size-to-fit
  "The size a note needs to show its text at a readable size, widening first (chart units)."
  [text {:keys [w]} {:keys [max-w max-h]} scale]
  (let [m (.createElement js/document "div")]
    (set! (.. m -style -cssText)
          (str "position:absolute;visibility:hidden;left:-9999px;top:0;box-sizing:border-box;padding:14px 8px 6px;"
               "font-family:var(--body);font-size:15px;font-weight:500;line-height:1.15;white-space:pre-wrap;overflow-wrap:break-word;"))
    (.append js/document.body m)
    (set! (.-textContent m) (str (if (seq text) text " ") "\u200b"))
    (let [[w h] (loop [w (min (max w 170) max-w)]
                  (set! (.. m -style -width) (str (* w scale) "px"))
                  (let [h (/ (+ (.-offsetHeight m) 4) scale)]
                    (if (or (<= h (min max-h (* w 0.9))) (>= w max-w))
                      [w h]
                      (recur (min max-w (+ w 40))))))]
      (.remove m)
      {:w w :h (max 34 (min h max-h))})))
