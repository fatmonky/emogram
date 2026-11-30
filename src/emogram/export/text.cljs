(ns emogram.export.text
  "Laying out text for the exported SVG. `measure` is (fn [text size weight] width-in-px):
  a canvas in the browser, a stub in tests."
  (:require [clojure.string :as str]))

(defn- split-long-word
  "A word wider than the line, split by character."
  [w size max-w measure weight]
  (let [[parts cur] (reduce (fn [[parts cur] ch]
                              (if (and (seq cur) (> (measure (str cur ch) size weight) max-w))
                                [(conj parts cur) ch]
                                [parts (str cur ch)]))
                            [[] ""] (seq w))]
    (cond-> parts (seq cur) (conj cur))))

(defn wrap
  "Word-wraps text to a width. Words wider than the line are split by character."
  ([text size max-w measure] (wrap text size max-w measure 400))
  ([text size max-w measure weight]
   (vec
    (mapcat
     (fn [para]
       (let [words (->> (str/split para #"\s+")
                        (remove str/blank?)
                        (mapcat #(if (<= (measure % size weight) max-w) [%] (split-long-word % size max-w measure weight))))
             [out line] (reduce (fn [[out line] w]
                                  (let [t (if (seq line) (str line " " w) w)]
                                    (if (and (seq line) (> (measure t size weight) max-w))
                                      [(conj out line) w]
                                      [out t])))
                                [[] ""] words)]
         (conj out line)))
     (str/split (str text) #"\n" -1)))))

(defn clip
  "Keeps at most n lines, ending the last with … if anything was cut."
  ([lines n size max-w measure] (clip lines n size max-w measure 400))
  ([lines n size max-w measure weight]
   (if (<= (count lines) n)
     lines
     (let [kept (subvec (vec lines) 0 n)
           last-line (loop [l (peek kept)]
                       (if (and (seq l) (> (measure (str l "…") size weight) max-w))
                         (recur (subs l 0 (dec (count l))))
                         l))]
       (conj (pop kept) (str (str/trimr last-line) "…"))))))

(defn fit-text
  "The largest font size (max-size down to min-size) at which the text fits the box; clips
  at min-size. Returns {:size :lines :line-height :clipped}."
  ([text box measure] (fit-text text box measure {}))
  ([text {:keys [w h]} measure {:keys [max-size min-size line-height weight pad]
                                :or {max-size 22 min-size 10 line-height 1.18 weight 500 pad 9}}]
   (let [max-w (- w (* 2 pad))
         max-h (- h (* 2 pad))]
     (or (some (fn [size]
                 (let [lines (wrap text size max-w measure weight)]
                   (when (<= (* (count lines) size line-height) max-h)
                     {:size size :lines lines :line-height (* size line-height) :clipped false})))
               (range max-size (dec min-size) -1))
         (let [lh (* min-size line-height)
               all (wrap text min-size max-w measure weight)
               lines (clip all (max 1 (js/Math.floor (/ max-h lh))) min-size max-w measure weight)]
           {:size min-size :lines lines :line-height lh :clipped (< (count lines) (count all))})))))

(defn esc
  "Escapes text for XML."
  [s]
  (str/replace (str s) #"[&<>\"']" {"&" "&amp;" "<" "&lt;" ">" "&gt;" "\"" "&quot;" "'" "&#39;"}))
