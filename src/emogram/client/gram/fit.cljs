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
