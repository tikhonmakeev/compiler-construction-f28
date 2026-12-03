//the bigger of two numbers: our own function with a condition
// (cond test a b) = if test then a else b
(func max (a b) (cond (greater a b) a b))  // definition of my `max` func
(max 3 7)  // 7
(max 10 2)  // 10
