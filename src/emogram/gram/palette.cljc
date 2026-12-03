(ns emogram.gram.palette)

(def interviewee-colors
  "One colour per Interviewee in the Overlay; chosen to stay distinct on light and dark backgrounds."
  ["#2f6fdf" "#e07a1f" "#2e9d5b" "#8b5cf6" "#d9467a"
   "#14a0b0" "#a16207" "#64748b" "#c026d3" "#65a30d"])

(defn color-for [index] (interviewee-colors (mod index (count interviewee-colors))))

(defn free-index
  "The first colour index nobody in `taken` has; once all are used, the least used one."
  [taken]
  (let [uses (frequencies taken)]
    (apply min-key #(get uses % 0) (reverse (range (count interviewee-colors))))))
